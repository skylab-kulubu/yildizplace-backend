package com.weblab.rplace.weblab.rplace;

import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.net.ServerSocket;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * When the SMTP server cannot be reached the person is told the mail did not go
 * (code mail_not_sent), the failure is logged at ERROR without the address, and
 * place_mail_send_total{result="failed"} counts it. No link is stored, so the
 * hourly limit does not count a mail that never went.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainer.class)
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
class MailNotSentTests {

	private static final String ADDRESS = "posta.gitmedi@std.yildiz.edu.tr";

	// A port nothing listens on: the connection is refused at once.
	@DynamicPropertySource
	static void deadMailServer(DynamicPropertyRegistry registry) throws Exception {
		int port;
		try (ServerSocket socket = new ServerSocket(0)) {
			port = socket.getLocalPort();
		}
		int closedPort = port;
		registry.add("spring.mail.host", () -> "127.0.0.1");
		registry.add("spring.mail.port", () -> closedPort);
		registry.add("spring.mail.properties.mail.smtp.connectiontimeout", () -> "2000");
	}

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private MeterRegistry meters;

	@Autowired
	private JdbcTemplate database;

	@Test
	void aMailThatCannotBeSentIsSaidLoggedAndCounted(CapturedOutput log) throws Exception {
		double failedBefore = failedSends();

		for (int i = 0; i < 6; i++) {
			askForALink()
					.andExpect(status().isServiceUnavailable())
					.andExpect(jsonPath("$.success").value(false))
					.andExpect(jsonPath("$.code").value("mail_not_sent"))
					.andExpect(jsonPath("$.message").value("E-posta şu an gönderilemedi. Lütfen birkaç dakika sonra yeniden deneyin."));
		}

		assertThat(failedSends() - failedBefore).isEqualTo(6.0);
		assertThat(log.getOut()).contains("\"level\":\"error\"").contains("could not be sent").contains("MailSendException");
		assertThat(log.getAll()).doesNotContain(ADDRESS);
		assertThat(database.queryForObject("select count(*) from user_tokens t join users u on u.id = t.user_id where u.school_mail = ?",
				Integer.class, ADDRESS)).isZero();
	}

	private double failedSends() {
		var counter = meters.find("place.mail.send").tag("result", "failed").counter();
		return counter == null ? 0 : counter.count();
	}

	private ResultActions askForALink() throws Exception {
		return mockMvc.perform(post("/api/users/register")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"schoolMail\":\"" + ADDRESS + "\"}"));
	}
}
