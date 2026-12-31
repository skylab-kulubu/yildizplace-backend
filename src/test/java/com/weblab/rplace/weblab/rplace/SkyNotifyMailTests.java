package com.weblab.rplace.weblab.rplace;

import com.weblab.rplace.weblab.rplace.core.security.eskylab.EskylabClient;
import com.weblab.rplace.weblab.rplace.core.utilities.mail.MailMayArriveResult;
import com.weblab.rplace.weblab.rplace.core.utilities.mail.skyNotify.SkyNotifyManager;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * PLACE_MAIL_SENDER=skynotify: the login link goes out through SkyNotify with a service account's
 * token. The person sees the same answers as with SMTP, SkyNotify is never asked to queue one
 * link's mail twice, and neither the log nor a trace carries an address, a link or a token.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class, SkyNotifyMailTests.ObservedErrors.class})
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
class SkyNotifyMailTests {

	private static final Pattern LINK = Pattern.compile("https://place\\.yildizskylab\\.com/play\\?token=([A-Za-z0-9_=-]+)");

	private static final ObjectMapper JSON = new ObjectMapper();

	private static final FakeSkyNotify skyNotify = new FakeSkyNotify();

	@DynamicPropertySource
	static void mailThroughSkyNotify(DynamicPropertyRegistry registry) {
		skyNotify.configureBackend(registry);
	}

	@AfterAll
	static void close() {
		skyNotify.close();
	}

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private MeterRegistry meters;

	@Autowired
	private JdbcTemplate database;

	@Autowired
	private TestClock clock;

	@Autowired
	private EskylabClient keycloak;

	@Autowired
	private RestClient.Builder restClientBuilder;

	/** The errors of observed calls, as a trace would keep them: with their messages and causes. */
	private static final List<String> observedErrors = new CopyOnWriteArrayList<>();

	@TestConfiguration(proxyBeanMethods = false)
	static class ObservedErrors {

		@Bean
		ObservationHandler<Observation.Context> errorRecorder() {
			return new ObservationHandler<>() {

				@Override
				public void onError(Observation.Context context) {
					var trace = new StringWriter();
					context.getError().printStackTrace(new PrintWriter(trace, true));
					observedErrors.add(trace.toString());
				}

				@Override
				public boolean supportsContext(Observation.Context context) {
					return true;
				}
			};
		}
	}

	@BeforeEach
	void nothingAskedYet() {
		skyNotify.reset();
		observedErrors.clear();
	}

	@Test
	void theLinkGoesThroughSkyNotifyAndLogsIn(CapturedOutput log) throws Exception {
		String address = "ayse.jeton@std.yildiz.edu.tr";
		double sentBefore = mails("sent");

		askForALink(address).andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true));

		assertThat(skyNotify.mails()).hasSize(1);
		var request = skyNotify.mails().get(0);
		JsonNode mail = JSON.readTree(request.body());
		assertThat(mail.propertyNames()).containsExactlyInAnyOrder("template_key", "recipient_email", "body_variables", "erase_after_send");
		assertThat(mail.path("template_key").asString()).isEqualTo("account.place-login-link");
		assertThat(mail.path("recipient_email").asString()).isEqualTo(address);
		assertThat(mail.path("erase_after_send").asBoolean()).isTrue();
		assertThat(request.authorization()).startsWith("Bearer service-token-");
		assertThat(request.requestId()).isNotBlank();
		String linkToken = linkToken(mail);
		// The key is stored for days: it names neither the person nor the link.
		assertThat(request.idempotencyKey()).startsWith("place:login-link:").doesNotContain("ayse").doesNotContain(linkToken);
		assertThat(mails("sent") - sentBefore).isEqualTo(1.0);

		MailLogin.openLink(mockMvc, linkToken).andExpect(jsonPath("$.success").value(true));
		assertLogSaysNothingOf(log, address, linkToken);
	}

	@Test
	void aMailSkyNotifyDoesNotTakeIsSaidLoggedAndNotCountedAsALink(CapturedOutput log) throws Exception {
		String address = "posta.alinmadi@std.yildiz.edu.tr";
		double failedBefore = mails("failed");
		skyNotify.answerNext(503, 503);

		askForALink(address)
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value("mail_not_sent"))
				.andExpect(jsonPath("$.message").value("E-posta şu an gönderilemedi. Lütfen birkaç dakika sonra yeniden deneyin."));

		assertThat(skyNotify.mails()).hasSize(2);
		assertThat(skyNotify.mails().get(1)).isEqualTo(skyNotify.mails().get(0));
		assertThat(mails("failed") - failedBefore).isEqualTo(1.0);
		assertThat(links(address)).isZero();
		assertThat(log.getOut()).contains("\"level\":\"error\"").contains("could not be sent").contains("SkyNotify").contains("status=503");
		String linkToken = linkToken(JSON.readTree(skyNotify.mails().get(0).body()));
		assertLogSaysNothingOf(log, address, linkToken);
		assertThat(observedErrors).isNotEmpty()
				.allSatisfy(error -> assertThat(error).doesNotContain(address).doesNotContain(linkToken));
	}

	@Test
	void aLostAnswerIsAskedForAgainWithTheSameKeyAndTheLinkWorks() throws Exception {
		String address = "yanit.kayip@std.yildiz.edu.tr";
		skyNotify.answerNext(FakeSkyNotify.NO_ANSWER);

		askForALink(address).andExpect(status().isOk());

		// SkyNotify answers a key it has seen with the first mail and queues none.
		assertThat(skyNotify.mails()).hasSize(2);
		assertThat(skyNotify.mails().get(1)).isEqualTo(skyNotify.mails().get(0));
		assertThat(links(address)).isEqualTo(1);
		MailLogin.openLink(mockMvc, linkToken(JSON.readTree(skyNotify.mails().get(1).body())))
				.andExpect(jsonPath("$.success").value(true));
	}

	// The mail of the first try may be on its way, whatever became of the second.
	@Test
	void aLinkWhoseAnswerWasLostStaysAndWorks() throws Exception {
		int person = 0;
		for (Integer[] answers : new Integer[][]{{FakeSkyNotify.NO_ANSWER, FakeSkyNotify.NO_ANSWER},
				{FakeSkyNotify.NO_ANSWER, 503}, {FakeSkyNotify.NO_ANSWER, 409}, {504, 504}, {503, 502}}) {
			String address = "yanit.gelmedi" + ++person + "@std.yildiz.edu.tr";
			skyNotify.reset();
			skyNotify.answerNext(answers);

			askForALink(address).andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("mail_not_sent"));

			assertThat(links(address)).as("after %s", List.of(answers)).isEqualTo(1);
			MailLogin.openLink(mockMvc, linkToken(JSON.readTree(skyNotify.mails().get(0).body())))
					.andExpect(jsonPath("$.success").value(true));
		}
	}

	@Test
	void withoutAConnectionTheMailCertainlyDidNotGo() throws Exception {
		int closedPort;
		try (ServerSocket socket = new ServerSocket(0)) {
			closedPort = socket.getLocalPort();
		}
		var unreachable = new SkyNotifyManager("http://127.0.0.1:" + closedPort, "place-service", FakeSkyNotify.CLIENT_SECRET,
				keycloak, restClientBuilder, clock, new SimpleMeterRegistry());

		var result = unreachable.sendLoginLink("ulasilmaz@std.yildiz.edu.tr", "https://place.test/play?token=t");

		assertThat(result.getCode()).isEqualTo("mail_not_sent");
		assertThat(result).isNotInstanceOf(MailMayArriveResult.class);
	}

	@Test
	void aSilentSkyNotifyFailsTheMailInTime() throws Exception {
		skyNotify.answerNext(FakeSkyNotify.SILENCE, FakeSkyNotify.SILENCE);
		long start = System.nanoTime();

		askForALink("sessiz.servis@std.yildiz.edu.tr")
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("mail_not_sent"));

		// Two tries of 5 seconds each (spring.http.clients.read-timeout).
		assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(14));
		assertThat(skyNotify.mails()).hasSize(2);
		assertThat(links("sessiz.servis@std.yildiz.edu.tr")).isEqualTo(1);
	}

	@Test
	void aMailSkyNotifyMayKeepIsSentAndWarnedAbout(CapturedOutput log) throws Exception {
		skyNotify.answerNext(201);

		askForALink("silinmez@std.yildiz.edu.tr").andExpect(status().isOk());

		assertThat(skyNotify.mails()).hasSize(1);
		assertThat(log.getOut()).contains("\"level\":\"warn\"").contains("without saying it will erase it");
	}

	// A missing template or role, or too many requests: the same request would be refused again.
	@Test
	void aRefusalIsNotTriedAgain() throws Exception {
		for (int refusal : new int[]{403, 404, 422, 429}) {
			skyNotify.reset();
			skyNotify.answerNext(refusal);

			askForALink("ret.edildi@std.yildiz.edu.tr")
					.andExpect(status().isServiceUnavailable())
					.andExpect(jsonPath("$.code").value("mail_not_sent"));

			assertThat(skyNotify.mails()).hasSize(1);
			assertThat(links("ret.edildi@std.yildiz.edu.tr")).isZero();
		}
	}

	@Test
	void everyLinkIsAMailOfItsOwnAndTheHourlyLimitHolds() throws Exception {
		String address = "cok.isteyen@std.yildiz.edu.tr";
		for (int i = 0; i < 5; i++) {
			askForALink(address).andExpect(status().isOk());
		}

		askForALink(address).andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value("rate_limited"));

		assertThat(skyNotify.mails()).hasSize(5);
		assertThat(skyNotify.mails()).extracting(FakeSkyNotify.MailRequest::idempotencyKey).doesNotHaveDuplicates();
	}

	@Test
	void theTokenIsKeptUntilItIsAboutToExpire() throws Exception {
		clock.advance(Duration.ofMinutes(10));
		askForALink("jeton.bir@std.yildiz.edu.tr").andExpect(status().isOk());
		askForALink("jeton.iki@std.yildiz.edu.tr").andExpect(status().isOk());
		assertThat(skyNotify.tokenRequests()).hasSize(1);
		assertThat(skyNotify.tokenRequests().get(0)).startsWith("Basic ").contains("grant_type=client_credentials");

		clock.advance(Duration.ofSeconds(271));
		askForALink("jeton.uc@std.yildiz.edu.tr").andExpect(status().isOk());
		assertThat(skyNotify.tokenRequests()).hasSize(2);
	}

	@Test
	void aRefusedTokenIsRenewedOnce() throws Exception {
		askForALink("jeton.gecerli@std.yildiz.edu.tr").andExpect(status().isOk());
		skyNotify.reset();
		skyNotify.answerNext(401);

		askForALink("jeton.eskidi@std.yildiz.edu.tr").andExpect(status().isOk());

		assertThat(skyNotify.tokenRequests()).hasSize(1);
		assertThat(skyNotify.mails()).hasSize(2);
		assertThat(skyNotify.mails().get(1).authorization()).isNotEqualTo(skyNotify.mails().get(0).authorization());
		assertThat(skyNotify.mails().get(1).idempotencyKey()).isEqualTo(skyNotify.mails().get(0).idempotencyKey());
	}

	@Test
	void aTokenRefusedTwiceIsNotTriedAgain() throws Exception {
		skyNotify.answerNext(401, 401);

		askForALink("jeton.hep.red@std.yildiz.edu.tr")
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("mail_not_sent"));

		assertThat(skyNotify.mails()).hasSize(2);
	}

	@Test
	void withoutATokenNothingReachesSkyNotify(CapturedOutput log) throws Exception {
		clock.advance(Duration.ofMinutes(10));
		skyNotify.refuseTokens(true);

		askForALink("jeton.yok@std.yildiz.edu.tr")
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("mail_not_sent"));

		assertThat(skyNotify.mails()).isEmpty();
		assertThat(log.getOut()).contains("could not be sent").contains("Keycloak").contains("unauthorized_client");
		assertThat(log.getAll()).doesNotContain("jeton.yok@").doesNotContain(FakeSkyNotify.CLIENT_SECRET);
	}

	@Nested
	@TestPropertySource(properties = "place.login.mode=both")
	class InBothMode {

		@Autowired
		private MockMvc mockMvc;

		@Test
		void theLinkGoesThroughSkyNotify() throws Exception {
			askForALink(mockMvc, "iki.kip@std.yildiz.edu.tr").andExpect(status().isOk());

			assertThat(skyNotify.mails()).hasSize(1);
		}
	}

	@Nested
	@TestPropertySource(properties = "place.login.mode=eskylab")
	class InEskylabMode {

		@Autowired
		private MockMvc mockMvc;

		@Test
		void noLinkIsMailed() throws Exception {
			askForALink(mockMvc, "kapali.kip@std.yildiz.edu.tr")
					.andExpect(status().isForbidden())
					.andExpect(jsonPath("$.code").value("mail_login_closed"));

			assertThat(skyNotify.mails()).isEmpty();
		}
	}

	private void assertLogSaysNothingOf(CapturedOutput log, String address, String linkToken) {
		assertThat(log.getAll()).doesNotContain(address).doesNotContain(linkToken)
				.doesNotContain("service-token-").doesNotContain(FakeSkyNotify.CLIENT_SECRET);
	}

	private double mails(String result) {
		return meters.get("place.mail.send").tag("result", result).counter().count();
	}

	private Integer links(String address) {
		return database.queryForObject("select count(*) from user_tokens t join users u on u.id = t.user_id where u.school_mail = ?",
				Integer.class, address);
	}

	private static String linkToken(JsonNode mail) {
		Matcher link = LINK.matcher(mail.path("body_variables").path("loginLink").asString());
		assertThat(link.matches()).isTrue();
		return link.group(1);
	}

	private ResultActions askForALink(String address) throws Exception {
		return askForALink(mockMvc, address);
	}

	private static ResultActions askForALink(MockMvc mockMvc, String address) throws Exception {
		return mockMvc.perform(post("/api/users/register")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"schoolMail\":\"" + address + "\"}"));
	}
}
