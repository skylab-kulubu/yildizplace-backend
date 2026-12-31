package com.weblab.rplace.weblab.rplace;

import com.weblab.rplace.weblab.rplace.core.utilities.mail.MailMayArriveResult;
import com.weblab.rplace.weblab.rplace.core.utilities.mail.javaMailSender.JavaMailSenderManager;
import com.weblab.rplace.weblab.rplace.core.utilities.results.Result;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;

import static java.nio.charset.StandardCharsets.US_ASCII;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * What an SMTP server's last word says about the mail: none after the whole mail went out means it may
 * still arrive (MailMayArriveResult, its link stays), a refusal means it did not go.
 */
class SmtpAnswerLostTests {

	private static final String SILENCE = "silence";
	private static final String HANG_UP = "hang up";

	@Test
	void noAnswerToTheWholeMailMeansItMayArrive() throws Exception {
		assertThat(send("250 ok", SILENCE)).isInstanceOf(MailMayArriveResult.class);
		assertThat(send("250 ok", HANG_UP)).isInstanceOf(MailMayArriveResult.class);
	}

	@Test
	void aRefusalMeansItDidNotGo() throws Exception {
		assertThat(send("250 ok", "554 no")).isNotInstanceOf(MailMayArriveResult.class);
		assertThat(send("550 no such person", "250 ok")).isNotInstanceOf(MailMayArriveResult.class);
	}

	@Test
	void aMailTheServerTookIsSent() throws Exception {
		assertThat(send("250 ok", "250 ok").isSuccess()).isTrue();
	}

	private Result send(String answerToRecipient, String answerToMail) throws Exception {
		try (var server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
			Thread.ofVirtual().start(() -> serve(server, answerToRecipient, answerToMail));

			var smtp = new JavaMailSenderImpl();
			smtp.setHost("127.0.0.1");
			smtp.setPort(server.getLocalPort());
			smtp.getJavaMailProperties().setProperty("mail.smtp.timeout", "1000");
			var sender = new JavaMailSenderManager(smtp, new SimpleMeterRegistry());
			ReflectionTestUtils.setField(sender, "from", "place@example.com");

			Result result = sender.sendLoginLink("smtp.yanit@std.yildiz.edu.tr", "https://place.test/play?token=t");
			if (!result.isSuccess()) {
				assertThat(result.getCode()).isEqualTo("mail_not_sent");
			}
			return result;
		}
	}

	private static void serve(ServerSocket server, String answerToRecipient, String answerToMail) {
		try (Socket client = server.accept();
				var in = new BufferedReader(new InputStreamReader(client.getInputStream(), US_ASCII))) {
			say(client, "220 test");
			boolean inMail = false;
			String line;
			while ((line = in.readLine()) != null) {
				if (inMail) {
					if (!line.equals(".")) {
						continue;
					}
					inMail = false;
					if (answerToMail.equals(HANG_UP)) {
						return;
					}
					if (!answerToMail.equals(SILENCE)) {
						say(client, answerToMail);
					}
				} else if (line.startsWith("DATA")) {
					inMail = true;
					say(client, "354 go on");
				} else if (line.startsWith("RCPT")) {
					say(client, answerToRecipient);
				} else {
					say(client, "250 ok");
				}
			}
		} catch (IOException e) {
			// The backend hung up; the test looks at its result.
		}
	}

	private static void say(Socket client, String answer) throws IOException {
		client.getOutputStream().write((answer + "\r\n").getBytes(US_ASCII));
	}
}
