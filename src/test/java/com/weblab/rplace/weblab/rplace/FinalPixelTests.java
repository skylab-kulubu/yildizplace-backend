package com.weblab.rplace.weblab.rplace;

import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.weblab.rplace.weblab.rplace.core.utilities.turnstile.TurnstileService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static com.weblab.rplace.weblab.rplace.FakeEskylab.claims;
import static com.weblab.rplace.weblab.rplace.FakeEskylab.placeClientRoles;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The final picture (FINAL_PIXEL_ENABLED=true): an admin loads it whole with PUT /api/finalPixels,
 * checked before anything changes; a placed pixel then takes its cell's final colour.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class})
@ActiveProfiles("test")
@TestPropertySource(properties = "final.pixel.enabled=true")
class FinalPixelTests {

	@RegisterExtension
	static final GreenMailExtension smtp = MailLogin.smtpServer();

	@DynamicPropertySource
	static void services(DynamicPropertyRegistry registry) {
		MailLogin.sendMailThrough(smtp, registry);
		FakeEskylab.configureBackend(registry);
	}

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate database;

	@MockitoBean
	private TurnstileService turnstile;

	private Cookie admin;

	@BeforeEach
	void logInAnAdmin() throws Exception {
		database.update("DELETE FROM final_pixels");
		admin = eskylabSession("final.admin@std.yildiz.edu.tr", "place:admin");
	}

	@Test
	void anAdminLoadsTheFinalPictureAndASummarySaysHowMuchOfTheCanvasItCovers() throws Exception {
		load("[{\"x\":0,\"y\":0,\"color\":\"FF4500\"},{\"x\":399,\"y\":399,\"color\":\"0x000000\"}]")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true));

		mockMvc.perform(get("/api/finalPixels/summary").cookie(admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.enabled").value(true))
				.andExpect(jsonPath("$.count").value(2))
				.andExpect(jsonPath("$.canvasCells").value(160000));
		assertThat(database.queryForObject("SELECT color FROM final_pixels WHERE x = 0 AND y = 0", String.class)).isEqualTo("ff4500");
		assertThat(database.queryForObject("SELECT count(*) FROM moderation_audit_log WHERE action = 'final_pixels_replaced'", Integer.class))
				.isPositive();
	}

	@Test
	void aNewPictureReplacesTheOldOne() throws Exception {
		load("[{\"x\":1,\"y\":1,\"color\":\"ffffff\"},{\"x\":2,\"y\":2,\"color\":\"ffffff\"}]").andExpect(status().isOk());
		load("[{\"x\":3,\"y\":3,\"color\":\"515252\"}]").andExpect(status().isOk());

		assertThat(database.queryForObject("SELECT count(*) FROM final_pixels", Integer.class)).isEqualTo(1);
	}

	@Test
	void aBadCellChangesNothingAndSaysWhich() throws Exception {
		load("[{\"x\":5,\"y\":5,\"color\":\"ffffff\"}]").andExpect(status().isOk());

		load("[{\"x\":6,\"y\":6,\"color\":\"ffffff\"},{\"x\":400,\"y\":0,\"color\":\"ffffff\"}]")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.message").value("Final resim yüklenmedi: 2. hücrenin konumu eksik ya da tuvalin dışında."));
		load("[{\"x\":6,\"y\":6,\"color\":\"123456\"}]")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Final resim yüklenmedi: 1. hücrenin rengi paletin dışında."));
		load("[{\"x\":6,\"y\":6,\"color\":\"ffffff\"},{\"x\":6,\"y\":6,\"color\":\"515252\"}]")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Final resim yüklenmedi: 2. hücre listede iki kez var."));

		load("[{\"y\":6,\"color\":\"ffffff\"}]")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Final resim yüklenmedi: 1. hücrenin konumu eksik ya da tuvalin dışında."));
		// An empty list would wipe the picture: refused.
		load("[]")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Final resim yüklenmedi: Liste boş."));

		assertThat(database.queryForList("SELECT x FROM final_pixels", Integer.class)).containsExactly(5);
	}

	@Test
	void aPlacedPixelTakesTheFinalColourEvenOnAnUnpaintedCell() throws Exception {
		load("[{\"x\":20,\"y\":30,\"color\":\"ff4500\"}]").andExpect(status().isOk());
		database.update("DELETE FROM pixels WHERE x = 20 AND y = 30");
		Cookie moderator = eskylabSession("final.moderator@std.yildiz.edu.tr", "place:moderator");
		passTurnstile(moderator);

		mockMvc.perform(post("/api/pixels/addPixel").cookie(moderator)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"x\":20,\"y\":30,\"color\":\"ffffff\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.color").value("ff4500"));
		assertThat(database.queryForObject("SELECT color FROM pixels WHERE x = 20 AND y = 30", String.class)).isEqualTo("ff4500");

		// A cell outside the picture cannot be placed in this mode.
		mockMvc.perform(post("/api/pixels/addPixel").cookie(moderator)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"x\":21,\"y\":30,\"color\":\"ffffff\"}"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value("final_pixel_not_found"));
	}

	@Test
	void inFinalModeAPersonStillWaitsBetweenPixelsAndAModeratorDoesNot() throws Exception {
		load("[{\"x\":40,\"y\":50,\"color\":\"ff4500\"},{\"x\":41,\"y\":50,\"color\":\"ff4500\"}]").andExpect(status().isOk());
		Cookie person = eskylabSession("final.kisi@std.yildiz.edu.tr");
		Cookie moderator = eskylabSession("final.beklemez@std.yildiz.edu.tr", "place:moderator");
		passTurnstile(person);
		passTurnstile(moderator);

		placeProtected(person, 40, 50).andExpect(status().isOk()).andExpect(jsonPath("$.data.color").value("ff4500"));
		placeProtected(person, 41, 50)
				.andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value("pixel_cooldown"));

		placeProtected(moderator, 40, 50).andExpect(status().isOk());
		placeProtected(moderator, 41, 50).andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true));
	}

	private ResultActions placeProtected(Cookie session, int x, int y) throws Exception {
		return mockMvc.perform(post("/api/pixels/addProtectedPixel").cookie(session)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"color\":\"ffffff\",\"number\":" + PlaceApi.packed(x, y) + ",\"token\":\"turnstile-passed\"}"));
	}

	private ResultActions load(String pixels) throws Exception {
		return mockMvc.perform(put("/api/finalPixels").cookie(admin)
				.contentType(MediaType.APPLICATION_JSON)
				.content(pixels));
	}

	private Cookie eskylabSession(String schoolMail, String... placeRoles) throws Exception {
		return EskylabLogin.logIn(mockMvc, claims("school_email", schoolMail, "resource_access", placeClientRoles(placeRoles)))
				.andReturn().getResponse().getCookie("user_token");
	}

	private void passTurnstile(Cookie session) throws Exception {
		when(turnstile.verifyToken("turnstile-passed")).thenReturn(true);
		mockMvc.perform(post("/api/userTokens/extendToken").cookie(session)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"securityToken\":\"turnstile-passed\"}"))
				.andExpect(jsonPath("$.success").value(true));
	}
}
