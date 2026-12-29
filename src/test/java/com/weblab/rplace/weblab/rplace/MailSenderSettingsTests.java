package com.weblab.rplace.weblab.rplace;

import com.weblab.rplace.weblab.rplace.core.utilities.mail.EmailService;
import com.weblab.rplace.weblab.rplace.core.utilities.mail.javaMailSender.JavaMailSenderManager;
import com.weblab.rplace.weblab.rplace.core.utilities.mail.skyNotify.SkyNotifyManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * PLACE_MAIL_SENDER (smtp or skynotify; smtp when unset) picks what the login link is mailed with.
 * A sender that cannot work stops the start, saying which variable is missing.
 */
@SpringBootTest
@Import(PostgresTestcontainer.class)
@ActiveProfiles("test")
class MailSenderSettingsTests {

	@Autowired
	private EmailService email;

	@Test
	void withoutASenderMailGoesOverSmtp() {
		assertThat(email).isInstanceOf(JavaMailSenderManager.class);
	}

	@Test
	void anUnknownSenderStopsTheApplicationFromStarting() {
		assertStartFails("PLACE_MAIL_SENDER must be one of smtp, skynotify; got 'graph'", "--place.mail.sender=graph");
	}

	@Test
	void skyNotifyWithoutItsSettingsStopsTheApplicationFromStarting() {
		assertStartFails("PLACE_MAIL_SENDER=skynotify needs SKYNOTIFY_URL (an http or https address), KEYCLOAK_SERVICE_CLIENT_SECRET",
				"--place.mail.sender=skynotify");
		assertStartFails("PLACE_MAIL_SENDER=skynotify needs KEYCLOAK_SERVICE_CLIENT_SECRET",
				"--place.mail.sender=skynotify", "--skynotify.url=https://notify.test/api/skynotify");
		assertStartFails("PLACE_MAIL_SENDER=skynotify needs SKYNOTIFY_URL (an http or https address)",
				"--place.mail.sender=skynotify", "--skynotify.url=notify.test", "--keycloak.service-client-secret=a-secret");
	}

	// Without the test profile, which sets spring.mail.*.
	@Test
	void skyNotifyNeedsNoMailServerSettings() {
		var application = new SpringApplicationBuilder(WeblabRplaceApplication.class, PostgresTestcontainer.class);

		try (var context = application.run("--place.mail.sender=skynotify",
				"--skynotify.url=https://notify.test/api/skynotify", "--keycloak.service-client-secret=a-secret",
				"--domain=localhost", "--turnstile.secret-key=test-turnstile-secret",
				"--place.trusted-proxy-ranges=172.16.0.0/12",
				"--place.maintenance.enabled=false", "--retention.sweep.mode=off",
				"--server.port=0", "--management.server.port=0")) {
			assertThat(context.getBean(EmailService.class)).isInstanceOf(SkyNotifyManager.class);
			assertThat(context.getBeanNamesForType(JavaMailSender.class)).isEmpty();
		}
	}

	private static void assertStartFails(String reason, String... settings) {
		var application = new SpringApplicationBuilder(WeblabRplaceApplication.class, PostgresTestcontainer.class)
				.profiles("test")
				.properties("server.port=0");

		assertThatThrownBy(() -> application.run(settings)).hasStackTraceContaining(reason);
	}
}
