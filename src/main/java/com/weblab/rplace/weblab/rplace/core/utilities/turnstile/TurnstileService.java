package com.weblab.rplace.weblab.rplace.core.utilities.turnstile;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.Map;

@Service
public class TurnstileService {

    private static final Logger log = LoggerFactory.getLogger(TurnstileService.class);

    private static final String VERIFY_URL = "https://challenges.cloudflare.com/turnstile/v0/siteverify";

    private final String secretKey;

    // From Boot's builder, so the call is observed and carries traceparent.
    private final RestClient restClient;

    public TurnstileService(@Value("${turnstile.secret-key}") String secretKey, RestClient.Builder restClientBuilder) {
        this.secretKey = secretKey;
        this.restClient = restClientBuilder.build();
    }

    public boolean verifyToken(String token) {
        if (token == null || token.isEmpty()) return false;

        MultiValueMap<String, String> map = new LinkedMultiValueMap<>();
        map.add("secret", secretKey);
        map.add("response", token);

        try {
            Map response = restClient.post().uri(VERIFY_URL)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(map)
                    .retrieve()
                    .body(Map.class);
            return (Boolean) response.get("success");
        } catch (Exception e) {
            // The person only sees a failed check; this line says the check itself did not work. The exception's
            // message stays out: it can quote the answer.
            log.warn("turnstile check failed: {}{}", e.getClass().getSimpleName(),
                    e instanceof RestClientResponseException answer ? " status=" + answer.getStatusCode().value() : "");
            return false;
        }
    }
}
