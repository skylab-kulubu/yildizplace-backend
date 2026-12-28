package com.weblab.rplace.weblab.rplace;

import com.weblab.rplace.weblab.rplace.core.utilities.mail.EmailService;
import com.weblab.rplace.weblab.rplace.core.utilities.mail.javaMailSender.JavaMailSenderManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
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

	private static void assertStartFails(String reason, String... settings) {
		var application = new SpringApplicationBuilder(WeblabRplaceApplication.class, PostgresTestcontainer.class)
				.profiles("test")
				.properties("server.port=0");

		assertThatThrownBy(() -> application.run(settings)).hasStackTraceContaining(reason);
	}
}
