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

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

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
 * stored and broadcast; a person places one pixel every 3 seconds,
 * also when two requests arrive at the same moment (UserDao.claimPlacement).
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

	@Autowired
	private DataSource dataSource;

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
				.andExpect(jsonPath("$.message").value("Piksel eklemek için son eklenen zamanı bekleyin!"));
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

	// Both requests get as far as the person's row and wait for it there, so both have read everything
	// else before either is decided: the way they would meet on two instances.
	@Test
	void ofTwoRequestsAtTheSameMomentOnlyOnePlacesAPixel() throws Exception {
		String schoolMail = "piksel.ayni.anda@std.yildiz.edu.tr";
		Cookie session = logIn(schoolMail);

		List<Future<Boolean>> requests = new ArrayList<>();
		ExecutorService browsers = Executors.newFixedThreadPool(2);
		try (Connection connection = dataSource.getConnection()) {
			connection.setAutoCommit(false);
			try (PreparedStatement row = connection.prepareStatement("SELECT id FROM users WHERE school_mail = ? FOR UPDATE")) {
				row.setString(1, schoolMail);
				row.executeQuery();
			}
			for (int x : List.of(111, 112)) {
				requests.add(browsers.submit(() -> place(session, x, 211, "ff4500")
						.andReturn().getResponse().getContentAsString().contains("\"success\":true")));
			}
			Instant giveUp = Instant.now().plusSeconds(20);
			// Only this database: the server has the other contexts' too.
			while (database.queryForObject("SELECT count(*) FROM pg_locks JOIN pg_stat_activity USING (pid) "
					+ "WHERE NOT granted AND datname = current_database()", Integer.class) < 2) {
				assertThat(Instant.now()).as("both requests wait for the row").isBefore(giveUp);
				Thread.sleep(50);
			}
			connection.commit();

			List<Boolean> placed = new ArrayList<>();
			for (Future<Boolean> request : requests) {
				placed.add(request.get(20, TimeUnit.SECONDS));
			}
			assertThat(placed).containsExactlyInAnyOrder(true, false);
		} finally {
			browsers.shutdownNow();
		}

		assertThat(database.queryForObject("SELECT count(*) FROM pixel_logs l JOIN users u ON u.id = l.user_id WHERE u.school_mail = ?",
				Integer.class, schoolMail)).isEqualTo(1);
		assertThat(coloursAt(111, 211).size() + coloursAt(112, 211).size()).isEqualTo(1);
	}

	@Test
	void aRefusedPixelDoesNotStartTheWait() throws Exception {
		Cookie session = logIn("piksel.renk@std.yildiz.edu.tr");

		place(session, 121, 221, "123456").andExpect(jsonPath("$.success").value(false));
		place(session, 121, 221, "ff4500").andExpect(jsonPath("$.success").value(true));
	}

	@Test
	void aPixelWithoutAColourIsRefused() throws Exception {
		Cookie session = logIn("piksel.renksiz@std.yildiz.edu.tr");

		mockMvc.perform(post("/api/pixels/addProtectedPixel").cookie(session)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"number\":" + PlaceApi.packed(131, 231) + ",\"token\":\"" + TURNSTILE_ANSWER + "\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value("color_invalid"));
		assertThat(coloursAt(131, 231)).isEmpty();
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
		return send(session, PlaceApi.packed(x, y), color);
	}

	private ResultActions send(Cookie session, long number, String color) throws Exception {
		return mockMvc.perform(post("/api/pixels/addProtectedPixel").cookie(session)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"color\":\"" + color + "\",\"number\":" + number + ",\"token\":\"" + TURNSTILE_ANSWER + "\"}"));
	}

	private List<String> coloursAt(int x, int y) {
		return database.queryForList("SELECT color FROM pixels WHERE x = ? AND y = ?", String.class, x, y);
	}

}
