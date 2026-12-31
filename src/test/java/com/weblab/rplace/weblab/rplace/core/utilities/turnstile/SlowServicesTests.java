package com.weblab.rplace.weblab.rplace.core.utilities.turnstile;

import com.weblab.rplace.weblab.rplace.PostgresTestcontainer;
import com.weblab.rplace.weblab.rplace.core.observability.TraceHeaders;
import com.weblab.rplace.weblab.rplace.core.security.eskylab.EskylabClient;
import com.weblab.rplace.weblab.rplace.core.utilities.mail.EmailService;
import com.weblab.rplace.weblab.rplace.core.utilities.mail.skyNotify.SkyNotifyManager;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.time.Clock;
import java.time.Duration;
import java.util.Collections;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

/**
 * A mail server, a Turnstile or a Keycloak that takes the connection and then says nothing: the person's
 * request goes on after the limits in application.properties instead of waiting for ever.
 */
@SpringBootTest
@Import(PostgresTestcontainer.class)
@ActiveProfiles("test")
class SlowServicesTests {

	private static final Duration MAIL_LIMIT = Duration.ofSeconds(20);
	private static final Duration TURNSTILE_LIMIT = Duration.ofSeconds(9);
	private static final Duration KEYCLOAK_LIMIT = Duration.ofSeconds(12);

	// Connections wait in the backlog; nobody accepts or answers them.
	private static final ServerSocket silent = silentServer();

	@DynamicPropertySource
	static void silentMailServer(DynamicPropertyRegistry registry) {
		registry.add("spring.mail.port", silent::getLocalPort);
	}

	@AfterAll
	static void close() throws IOException {
		silent.close();
	}

	@Autowired
	private EmailService email;

	@Autowired
	private RestClient.Builder restClientBuilder;

	@Autowired
	private TraceHeaders traceHeaders;

	@Test
	void aSilentMailServerFailsTheMail() {
		var result = assertTimeoutPreemptively(MAIL_LIMIT, () -> email.sendLoginLink("yavas.posta@std.yildiz.edu.tr", "https://place.test/play?token=t"));

		assertThat(result.isSuccess()).isFalse();
		assertThat(result.getCode()).isEqualTo("mail_not_sent");
	}

	@Test
	void aSilentTurnstileFailsTheCheck() {
		var turnstile = new TurnstileService("secret", restClientBuilder, "http://127.0.0.1:" + silent.getLocalPort() + "/");

		assertThat(assertTimeoutPreemptively(TURNSTILE_LIMIT, () -> turnstile.verifyToken("token"))).isFalse();
	}

	// Mail through SkyNotify needs a token first. Each request waits its own 5 seconds; one after the
	// other, five would take 25.
	@Test
	void aSilentKeycloakDoesNotLineUpTheMails() throws Exception {
		String address = "http://127.0.0.1:" + silent.getLocalPort();
		var keycloak = new EskylabClient(address + "/realms/e-skylab", "place", "secret", "https://place.test/callback", traceHeaders);
		var skyNotify = new SkyNotifyManager(address, "place-service", "secret", keycloak, restClientBuilder,
				Clock.systemUTC(), new SimpleMeterRegistry());
		Callable<String> mail = () -> skyNotify.sendLoginLink("sirada@std.yildiz.edu.tr", "https://place.test/play?token=t").getCode();

		try (var people = Executors.newFixedThreadPool(5)) {
			var codes = assertTimeoutPreemptively(KEYCLOAK_LIMIT, () -> people.invokeAll(Collections.nCopies(5, mail)));

			assertThat(codes).extracting(Future::resultNow).containsOnly("mail_not_sent");
		}
	}

	private static ServerSocket silentServer() {
		try {
			return new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}
}
