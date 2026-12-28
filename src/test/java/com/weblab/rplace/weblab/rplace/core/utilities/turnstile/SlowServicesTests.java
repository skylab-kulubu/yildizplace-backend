package com.weblab.rplace.weblab.rplace.core.utilities.turnstile;

import com.weblab.rplace.weblab.rplace.PostgresTestcontainer;
import com.weblab.rplace.weblab.rplace.core.utilities.mail.EmailService;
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
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

/**
 * A mail server or a Turnstile that takes the connection and then says nothing: the person's
 * request goes on after the limits in application.properties instead of waiting for ever.
 */
@SpringBootTest
@Import(PostgresTestcontainer.class)
@ActiveProfiles("test")
class SlowServicesTests {

	private static final Duration MAIL_LIMIT = Duration.ofSeconds(20);
	private static final Duration TURNSTILE_LIMIT = Duration.ofSeconds(9);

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

	private static ServerSocket silentServer() {
		try {
			return new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}
}
