package com.weblab.rplace.weblab.rplace;

import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.weblab.rplace.weblab.rplace.core.utilities.mail.EmailService;
import com.weblab.rplace.weblab.rplace.core.utilities.turnstile.TurnstileService;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * While a request waits for the mail server or Turnstile it holds no database connection
 * (spring.jpa.open-in-view=false), so a slow one of them does not use up the pool.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainer.class)
@ActiveProfiles("test")
class ConnectionsWhileWaitingTests {

	@RegisterExtension
	static final GreenMailExtension smtp = MailLogin.smtpServer();

	@DynamicPropertySource
	static void mailServer(DynamicPropertyRegistry registry) {
		MailLogin.sendMailThrough(smtp, registry);
	}

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private HikariDataSource dataSource;

	@Autowired
	private JdbcTemplate database;

	@MockitoSpyBean
	private EmailService email;

	@MockitoBean
	private TurnstileService turnstile;

	@Test
	void waitingForTheMailServerOrTurnstileHoldsNoConnection() throws Exception {
		AtomicInteger duringMail = new AtomicInteger(-1);
		AtomicInteger duringTurnstile = new AtomicInteger(-1);
		doAnswer(invocation -> {
			duringMail.set(connectionsInUse());
			return invocation.callRealMethod();
		}).when(email).sendMail(anyString(), anyString(), anyString());
		when(turnstile.verifyToken(any())).thenAnswer(invocation -> {
			duringTurnstile.set(connectionsInUse());
			return true;
		});

		Cookie session = logIn("bekleyen.istek@std.yildiz.edu.tr");
		extend(session).andExpect(jsonPath("$.success").value(true));
		assertThat(database.queryForObject("SELECT count(*) FROM user_tokens WHERE kind = 'SESSION'"
				+ " AND cloudflare_token = 'turnstile-passed' AND valid_until IS NOT NULL", Integer.class)).isEqualTo(1);

		assertThat(duringMail).hasValue(0);
		assertThat(duringTurnstile).hasValue(0);
	}

	// Someone logs out in another tab meanwhile: the session is read before the wait and written after
	// it, and the write must not bring the deleted row back.
	@Test
	void aSessionThatEndsDuringTheWaitStaysEnded() throws Exception {
		Cookie session = logIn("biten.oturum@std.yildiz.edu.tr");
		when(turnstile.verifyToken(any())).thenAnswer(invocation -> {
			assertThat(database.update("DELETE FROM user_tokens WHERE kind = 'SESSION'")).isPositive();
			return true;
		});

		extend(session)
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value("session_not_found"));

		assertThat(database.queryForObject("SELECT count(*) FROM user_tokens WHERE kind = 'SESSION'", Integer.class)).isZero();
	}

	private int connectionsInUse() {
		return dataSource.getHikariPoolMXBean().getActiveConnections();
	}

	private Cookie logIn(String schoolMail) throws Exception {
		return MailLogin.openLink(mockMvc, MailLogin.requestLink(mockMvc, smtp, schoolMail))
				.andExpect(jsonPath("$.success").value(true))
				.andReturn().getResponse().getCookie("user_token");
	}

	private ResultActions extend(Cookie session) throws Exception {
		return mockMvc.perform(post("/api/userTokens/extendToken").cookie(session)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"securityToken\":\"turnstile-passed\"}"));
	}
}
