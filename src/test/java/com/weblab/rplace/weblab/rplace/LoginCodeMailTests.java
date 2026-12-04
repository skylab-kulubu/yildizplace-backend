package com.weblab.rplace.weblab.rplace;

import com.icegreen.greenmail.configuration.GreenMailConfiguration;
import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.ServerSetupTest;
import jakarta.mail.Message;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Requesting a login link sends it over SMTP to the school address that asked for it.
 * The link points at the frontend (PLACE_FRONTEND_URL, production's by default).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainer.class)
@ActiveProfiles("test")
class LoginCodeMailTests {

	private static final String SENDER = "place@test.local";
	private static final String SMTP_PASSWORD = "smtp-test-password";

	@RegisterExtension
	static final GreenMailExtension smtp = new GreenMailExtension(ServerSetupTest.SMTP.dynamicPort())
			.withConfiguration(GreenMailConfiguration.aConfig().withUser(SENDER, SENDER, SMTP_PASSWORD))
			.withPerMethodLifecycle(false);

	@DynamicPropertySource
	static void mailServer(DynamicPropertyRegistry registry) {
		registry.add("spring.mail.host", () -> "127.0.0.1");
		registry.add("spring.mail.port", () -> smtp.getSmtp().getPort());
		registry.add("spring.mail.username", () -> SENDER);
		registry.add("spring.mail.password", () -> SMTP_PASSWORD);
	}

	@Autowired
	private MockMvc mockMvc;

	@Test
	void requestingALoginLinkMailsItToTheSchoolAddress() throws Exception {
		mockMvc.perform(post("/api/users/register")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"schoolMail\":\"ayse.yilmaz@std.yildiz.edu.tr\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true));

		assertThat(smtp.waitForIncomingEmail(5_000, 1)).isTrue();
		MimeMessage[] received = smtp.getReceivedMessages();
		assertThat(received).hasSize(1);
		assertThat(received[0].getRecipients(Message.RecipientType.TO))
				.extracting(Object::toString)
				.containsExactly("ayse.yilmaz@std.yildiz.edu.tr");
		assertThat(received[0].getSubject()).isEqualTo("YıldızPlace Giriş Bağlantısı");
	}

	@Test
	void theMailedLinkPointsAtProductionsFrontendByDefault() throws Exception {
		assertThat(mailedText(mockMvc, "can.demir@std.yildiz.edu.tr"))
				.containsPattern("href=\"https://place\\.yildizskylab\\.com/play\\?token=[A-Za-z0-9_=-]+\"");
	}

	@Nested
	@TestPropertySource(properties = "place.frontend-url=https://place.test/")
	class WithAFrontendUrl {

		@Autowired
		private MockMvc mockMvc;

		@Test
		void theMailedLinkPointsAtThatFrontend() throws Exception {
			String text = mailedText(mockMvc, "elif.sahin@std.yildiz.edu.tr");
			assertThat(text).containsPattern("href=\"https://place\\.test/play\\?token=[A-Za-z0-9_=-]+\"");
			assertThat(text).doesNotContain("place.yildizskylab.com");
		}
	}

	/** The text of the login mail sent to the address; the mailboxes are emptied before and after. */
	private static String mailedText(MockMvc mockMvc, String schoolMail) throws Exception {
		smtp.purgeEmailFromAllMailboxes();
		mockMvc.perform(post("/api/users/register")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"schoolMail\":\"" + schoolMail + "\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true));

		assertThat(smtp.waitForIncomingEmail(5_000, 1)).isTrue();
		MimeMessage[] mails = smtp.getReceivedMessagesForDomain(schoolMail);
		assertThat(mails).isNotEmpty();
		String text = MailLogin.textOf(mails[mails.length - 1]);
		smtp.purgeEmailFromAllMailboxes();
		return text;
	}

}
