package com.weblab.rplace.weblab.rplace;

import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.weblab.rplace.weblab.rplace.core.utilities.turnstile.TurnstileService;
import com.weblab.rplace.weblab.rplace.entities.Pixel;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A student places a pixel the way the frontend does: the mail login, the Turnstile answer, then
 * POST /api/pixels/addProtectedPixel with the cell packed into a number. An accepted pixel is
 * stored and broadcast; a person places one pixel every 3 seconds (RateLimitService).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainer.class)
@ActiveProfiles("test")
class PixelPlacementTests {

	private static final String TURNSTILE_ANSWER = "turnstile-passed";

	@RegisterExtension
	static final GreenMailExtension smtp = MailLogin.smtpServer();

	@DynamicPropertySource
	static void mailServer(DynamicPropertyRegistry registry) {
		MailLogin.sendMailThrough(smtp, registry);
	}

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate database;

	@MockitoBean
	private TurnstileService turnstile;

	@MockitoSpyBean
	private SimpMessagingTemplate broadcasts;

	@Test
	void aPersonPlacesOnePixelEveryThreeSeconds() throws Exception {
		Cookie first = logIn("piksel.bir@std.yildiz.edu.tr");
		Cookie second = logIn("piksel.iki@std.yildiz.edu.tr");

		place(first, 101, 201, "ff4500")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.x").value(101))
				.andExpect(jsonPath("$.data.y").value(201))
				.andExpect(jsonPath("$.data.color").value("ff4500"));
		place(first, 102, 201, "ff4500")
				.andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.code").value("pixel_cooldown"))
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.message").value("Çok fazla istek!"));
		// The limit is each person's own.
		place(second, 103, 201, "ffffff").andExpect(jsonPath("$.success").value(true));

		assertThat(coloursAt(101, 201)).containsExactly("ff4500");
		assertThat(coloursAt(102, 201)).isEmpty();
		assertThat(coloursAt(103, 201)).containsExactly("ffffff");
		verify(broadcasts, times(2)).convertAndSend(eq("/topic/pixels"), any(Pixel.class));

		Thread.sleep(3500);
		place(first, 102, 201, "ff4500").andExpect(jsonPath("$.success").value(true));
		assertThat(coloursAt(102, 201)).containsExactly("ff4500");
	}

	@Test
	void aNumberThatDoesNotUnpackToACellPaintsNothing() throws Exception {
		Cookie session = logIn("piksel.uc@std.yildiz.edu.tr");

		send(session, 0, "ff4500")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value("pixel_request_invalid"));

		verify(broadcasts, times(0)).convertAndSend(eq("/topic/pixels"), any(Pixel.class));
	}

	private Cookie logIn(String schoolMail) throws Exception {
		Cookie session = MailLogin.openLink(mockMvc, MailLogin.requestLink(mockMvc, smtp, schoolMail))
				.andExpect(jsonPath("$.success").value(true))
				.andReturn().getResponse().getCookie("user_token");
		when(turnstile.verifyToken(TURNSTILE_ANSWER)).thenReturn(true);
		mockMvc.perform(post("/api/userTokens/extendToken").cookie(session)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"securityToken\":\"" + TURNSTILE_ANSWER + "\"}"))
				.andExpect(jsonPath("$.success").value(true));
		return session;
	}

	private ResultActions place(Cookie session, int x, int y, String color) throws Exception {
		return send(session, packed(x, y), color);
	}

	private ResultActions send(Cookie session, long number, String color) throws Exception {
		return mockMvc.perform(post("/api/pixels/addProtectedPixel").cookie(session)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"color\":\"" + color + "\",\"number\":" + number + ",\"token\":\"" + TURNSTILE_ANSWER + "\"}"));
	}

	private List<String> coloursAt(int x, int y) {
		return database.queryForList("SELECT color FROM pixels WHERE x = ? AND y = ?", String.class, x, y);
	}

	/** The cell as the frontend sends it, an unsigned 32-bit number; PixelManager unpacks it with the same 10-second window. */
	private static long packed(int x, int y) {
		int window = (int) (System.currentTimeMillis() / 1000L / 10);
		return ((0xA5 << 24 | x << 12 | y) ^ 68524471 ^ (window * (int) 2654435761L)) & 0xFFFFFFFFL;
	}

}
