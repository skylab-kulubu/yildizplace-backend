package com.weblab.rplace.weblab.rplace.core.utilities.mail.skyNotify;

import com.nimbusds.oauth2.sdk.token.AccessToken;
import com.weblab.rplace.weblab.rplace.business.constants.Messages;
import com.weblab.rplace.weblab.rplace.core.observability.RequestIdFilter;
import com.weblab.rplace.weblab.rplace.core.security.eskylab.EskylabClient;
import com.weblab.rplace.weblab.rplace.core.security.eskylab.EskylabLoginException;
import com.weblab.rplace.weblab.rplace.core.utilities.mail.EmailService;
import com.weblab.rplace.weblab.rplace.core.utilities.mail.MailMayArriveResult;
import com.weblab.rplace.weblab.rplace.core.utilities.mail.javaMailSender.JavaMailSenderManager;
import com.weblab.rplace.weblab.rplace.core.utilities.results.ErrorCodes;
import com.weblab.rplace.weblab.rplace.core.utilities.results.ErrorResult;
import com.weblab.rplace.weblab.rplace.core.utilities.results.Result;
import com.weblab.rplace.weblab.rplace.core.utilities.results.SuccessResult;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.ConnectException;
import java.net.http.HttpConnectTimeoutException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Sends mail through SkyNotify, the platform's mail service (PLACE_MAIL_SENDER=skynotify):
 * POST /v1/mail_tasks/single with an access token of Place's own service account. The wording is
 * SkyNotify's template; Place gives the address and the link. erase_after_send: SkyNotify does not
 * track the mail and keeps neither the address nor the link once it is sent.
 *
 * <p>Counted and logged as mail over SMTP is (JavaMailSenderManager). "sent" is SkyNotify having
 * taken the mail; it sends it moments later. Log lines carry no address, link or token.
 */
public class SkyNotifyManager implements EmailService {

    private static final Logger log = LoggerFactory.getLogger(SkyNotifyManager.class);

    // A system template of SkyNotify's; account.* mail goes out in the lane of login mail.
    static final String LOGIN_LINK_TEMPLATE = "account.place-login-link";

    private static final int RENEW_BEFORE_SECONDS = 30;

    private final String clientId;

    private final String clientSecret;

    private final EskylabClient keycloak;

    // From Boot's builder, so the call is observed, carries traceparent and has a time limit (spring.http.clients).
    private final RestClient restClient;

    private final Clock clock;

    private final Counter sent;

    private final Counter failed;

    private record CachedToken(String value, Instant renewAt) {
    }

    private volatile CachedToken token;

    // SkyNotify did not take the mail. Its answer is left out: Spring's own exception quotes the
    // body, and the call's observation puts the exception into the trace.
    private static final class NotTaken extends RuntimeException {

        private final int status;

        private NotTaken(int status) {
            super("status=" + status);
            this.status = status;
        }
    }

    public SkyNotifyManager(@Value("${skynotify.url}") String url,
                            @Value("${keycloak.service-client-id}") String clientId,
                            @Value("${keycloak.service-client-secret}") String clientSecret,
                            EskylabClient keycloak, RestClient.Builder restClientBuilder,
                            Clock clock, MeterRegistry meterRegistry) {
        List<String> missing = new ArrayList<>();
        if (!url.trim().matches("https?://\\S+")) {
            missing.add("SKYNOTIFY_URL (an http or https address)");
        }
        if (clientId.isBlank()) {
            missing.add("KEYCLOAK_SERVICE_CLIENT_ID");
        }
        if (clientSecret.isBlank()) {
            missing.add("KEYCLOAK_SERVICE_CLIENT_SECRET");
        }
        if (keycloak.missingSettings().contains("KEYCLOAK_ISSUER")) {
            missing.add("KEYCLOAK_ISSUER");
        }
        if (!missing.isEmpty()) {
            throw new IllegalStateException("PLACE_MAIL_SENDER=skynotify needs " + String.join(", ", missing));
        }
        this.clientId = clientId.trim();
        this.clientSecret = clientSecret;
        this.keycloak = keycloak;
        this.restClient = restClientBuilder.baseUrl(url.trim().replaceAll("/+$", "")).build();
        this.clock = clock;
        this.sent = meterRegistry.counter(JavaMailSenderManager.SEND_METRIC, "result", "sent");
        this.failed = meterRegistry.counter(JavaMailSenderManager.SEND_METRIC, "result", "failed");
    }

    @Override
    public Result sendLoginLink(String to, String link) {
        Map<String, Object> mail = Map.of(
                "template_key", LOGIN_LINK_TEMPLATE,
                "recipient_email", to,
                "body_variables", Map.of("loginLink", link),
                "erase_after_send", true);
        // The same on both tries: a mail SkyNotify took without us hearing its answer is not queued twice.
        String idempotencyKey = "place:login-link:" + UUID.randomUUID() + ":v1";
        // Of the first try; a refusal of the second does not say what became of it.
        boolean mayHaveBeenTaken = false;
        try {
            Map<?, ?> answer;
            try {
                answer = post(mail, idempotencyKey);
            } catch (RestClientException | NotTaken e) {
                if (e instanceof NotTaken refusal) {
                    if (refusal.status == 401) {
                        token = null;
                    } else if (refusal.status < 500) {
                        throw e;
                    }
                }
                mayHaveBeenTaken = mayHaveBeenTaken(e);
                answer = post(mail, idempotencyKey);
            }
            if (answer == null || !Boolean.TRUE.equals(answer.get("erase_after_send"))) {
                log.warn("SkyNotify took a login mail without saying it will erase it (erase_after_send)");
            }
            sent.increment();
            return new SuccessResult(Messages.emailSent);
        } catch (EskylabLoginException | RuntimeException e) {
            failed.increment();
            log.error("Mail \"{}\" could not be sent ({} failures since start): {}",
                    LOGIN_LINK_TEMPLATE, (long) failed.count(), reason(e));
            return mayHaveBeenTaken || mayHaveBeenTaken(e)
                    ? new MailMayArriveResult() : new ErrorResult(Messages.emailNotSent, ErrorCodes.MAIL_NOT_SENT);
        }
    }

    // No answer to a request that went out. 500 and 503 are SkyNotify's own no; another 5xx is a proxy
    // that lost the answer (502, 504). Without a connection, or without a token, nothing went out.
    private static boolean mayHaveBeenTaken(Exception e) {
        if (e instanceof NotTaken refusal) {
            return refusal.status > 500 && refusal.status != 503;
        }
        return e instanceof RestClientException
                && !(e.getCause() instanceof ConnectException || e.getCause() instanceof HttpConnectTimeoutException);
    }

    private Map<?, ?> post(Map<String, Object> mail, String idempotencyKey) throws EskylabLoginException {
        String accessToken = accessToken();
        String requestId = MDC.get(RequestIdFilter.MDC_KEY);
        return restClient.post().uri("/v1/mail_tasks/single")
                .headers(headers -> {
                    headers.setBearerAuth(accessToken);
                    headers.set("Idempotency-Key", idempotencyKey);
                    if (requestId != null) {
                        headers.set(RequestIdFilter.HEADER, requestId);
                    }
                })
                .contentType(MediaType.APPLICATION_JSON)
                .body(mail)
                .retrieve()
                .onStatus(status -> !status.is2xxSuccessful(), (request, answer) -> {
                    throw new NotTaken(answer.getStatusCode().value());
                })
                .body(Map.class);
    }

    // Kept until shortly before it expires. Two requests that find it gone each ask for one: harmless.
    private String accessToken() throws EskylabLoginException {
        CachedToken known = token;
        if (known == null || !clock.instant().isBefore(known.renewAt())) {
            AccessToken fresh = keycloak.serviceToken(clientId, clientSecret);
            known = new CachedToken(fresh.getValue(), clock.instant().plusSeconds(fresh.getLifetime() - RENEW_BEFORE_SECONDS));
            token = known;
        }
        return known.value();
    }

    // Keycloak's failures say what went wrong (EskylabLoginException). Of SkyNotify's only the status,
    // or the class when there was no answer.
    private static String reason(Exception e) {
        if (e instanceof EskylabLoginException) {
            return "Keycloak: " + e.getMessage();
        }
        return "SkyNotify: " + (e instanceof NotTaken ? e.getMessage() : e.getClass().getSimpleName());
    }
}
