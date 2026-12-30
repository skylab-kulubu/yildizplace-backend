package com.weblab.rplace.weblab.rplace;

import com.weblab.rplace.weblab.rplace.dataAccess.abstracts.PixelDao;
import com.weblab.rplace.weblab.rplace.entities.dtos.FillDto;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.Query;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Timestamp;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static com.weblab.rplace.weblab.rplace.FakeEskylab.claims;
import static com.weblab.rplace.weblab.rplace.FakeEskylab.placeClientRoles;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Bringing an area back (bringBackPixels) undoes the last placement on each of its cells, however
 * often it is asked for, shows open canvases the colours it wrote, and does not hold the area locked
 * until the end. The public list of cells changed in a time range says each cell once.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainer.class)
@ActiveProfiles("test")
class BringBackPixelsTests {

	private static final String BLUE = "2450a4";
	private static final String RED = "be0039";
	private static final String GREEN = "00a368";

	@DynamicPropertySource
	static void services(DynamicPropertyRegistry registry) {
		FakeEskylab.configureBackend(registry);
	}

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate database;

	@Autowired
	private DataSource dataSource;

	@MockitoSpyBean
	private SimpMessagingTemplate broadcasts;

	private Cookie admin;

	private long placed;

	@BeforeEach
	void anEmptyCanvas() throws Exception {
		database.execute("TRUNCATE pixels, pixel_logs RESTART IDENTITY CASCADE");
		placed = System.currentTimeMillis() - 600_000;
		admin = EskylabLogin.logIn(mockMvc, claims("school_email", "tuval.yonetici@std.yildiz.edu.tr",
				"resource_access", placeClientRoles("place:admin"))).andReturn().getResponse().getCookie("user_token");
		clearInvocations(broadcasts);
	}

	@Test
	void theVandalsColourDoesNotComeBackTheSecondTime() throws Exception {
		place(5, 5, BLUE);
		place(5, 5, RED);

		bringBack(5, 5, 5, 5).andExpect(status().isOk());
		assertThat(colour(5, 5)).isEqualTo(BLUE);
		// Asked for twice, it is brought back once.
		bringBack(5, 5, 5, 5).andExpect(status().isOk());
		assertThat(colour(5, 5)).isEqualTo(BLUE);

		place(5, 5, GREEN);
		bringBack(5, 5, 5, 5).andExpect(status().isOk());
		assertThat(colour(5, 5)).isEqualTo(BLUE);
	}

	@Test
	void aCellPlacedOnceTurnsWhiteAndAFillIsBroughtBackToo() throws Exception {
		place(6, 6, RED);
		place(6, 7, BLUE);
		mockMvc.perform(post("/api/pixels/fill").cookie(admin).contentType(MediaType.APPLICATION_JSON)
				.content("{\"startX\":6,\"startY\":7,\"endX\":6,\"endY\":7,\"color\":\"" + GREEN + "\"}")).andExpect(status().isOk());

		bringBack(6, 6, 6, 7).andExpect(status().isOk());

		assertThat(colour(6, 6)).isEqualTo("ffffff");
		assertThat(colour(6, 7)).isEqualTo(BLUE);
	}

	@Test
	void openCanvasesAreShownTheColoursThatWereWritten() throws Exception {
		for (int x = 10; x <= 11; x++) {
			for (int y = 10; y <= 12; y++) {
				place(x, y, y == 12 ? GREEN : BLUE);
				place(x, y, RED);
			}
		}
		// Not vandalised: brought back to what it already is, so nothing to show.
		place(12, 10, RED);
		place(12, 10, RED);

		// The request may carry a colour; it paints nothing.
		mockMvc.perform(post("/api/pixels/bringBackPixels").cookie(admin).contentType(MediaType.APPLICATION_JSON)
				.content("{\"startX\":10,\"startY\":10,\"endX\":12,\"endY\":12,\"color\":\"000000\"}")).andExpect(status().isOk());

		assertThat(shownFills()).containsExactlyInAnyOrder(
				new FillDto(10, 10, 11, 11, BLUE, null),
				new FillDto(10, 12, 11, 12, GREEN, null));
	}

	@Test
	void aLargeAreaIsBroughtBackInPartsAndOnlyThatArea() throws Exception {
		database.update("INSERT INTO pixels (x, y, color) SELECT x, y, ? FROM generate_series(0, 59) x, generate_series(0, 59) y", RED);
		log(BLUE);
		log(RED);

		// Someone is placing a pixel on the area's last column and has not finished.
		bringBackHeldUpAt(49, 0, () -> {
			// The first columns are done and free again, not locked until the end.
			assertThat(database.queryForObject("SELECT count(*) FROM pixels WHERE x = 0 AND color = ?", Integer.class, BLUE)).isEqualTo(60 - 10);
			assertThat(database.queryForList("SELECT id FROM pixels WHERE x = 0 FOR UPDATE SKIP LOCKED")).hasSize(60);
		});

		assertThat(database.queryForObject("SELECT count(*) FROM pixels WHERE color = ? AND x < 50 AND y < 50", Integer.class, BLUE)).isEqualTo(2500);
		assertThat(database.queryForObject("SELECT count(*) FROM pixels WHERE color = ?", Integer.class, RED)).isEqualTo(3600 - 2500);
	}

	@Test
	void aPixelPlacedWhileTheAreaIsBroughtBackStays() throws Exception {
		database.update("INSERT INTO pixels (x, y, color) SELECT x, y, ? FROM generate_series(0, 49) x, generate_series(0, 49) y", RED);
		log(BLUE);
		log(RED);

		// The first part waits; the last column's turn has not come.
		bringBackHeldUpAt(0, 0, () -> {
			database.update("UPDATE pixels SET color = ? WHERE x = 49 AND y = 49", GREEN);
			database.update("INSERT INTO pixel_logs (pixel_id, new_color, placed_at) SELECT id, ?, ? FROM pixels WHERE x = 49 AND y = 49",
					GREEN, new Timestamp(System.currentTimeMillis()));
		});

		assertThat(colour(49, 49)).isEqualTo(GREEN);
		assertThat(database.queryForObject("SELECT count(*) FROM pixels WHERE color = ?", Integer.class, BLUE)).isEqualTo(2500 - 1);
	}

	@Test
	void anAreaBeyondTheCanvasEndsAtItsEdge() throws Exception {
		place(399, 399, BLUE);
		place(399, 399, RED);

		bringBack(-5, -5, Integer.MAX_VALUE, Integer.MAX_VALUE).andExpect(status().isOk());

		assertThat(colour(399, 399)).isEqualTo(BLUE);
	}

	@Test
	void whoBroughtACellBackIsInItsHistory() throws Exception {
		place(7, 7, BLUE);
		place(7, 7, RED);

		bringBack(7, 7, 7, 7).andExpect(status().isOk());

		mockMvc.perform(get("/api/pixelLogs/getPixelLogsByXAndY").param("x", "7").param("y", "7").cookie(admin))
				.andExpect(jsonPath("$.data.length()").value(3))
				.andExpect(jsonPath("$.data[0].newColor").value(BLUE))
				.andExpect(jsonPath("$.data[0].restored").value(true))
				.andExpect(jsonPath("$.data[0].user.schoolMail").value("tuval.yonetici@std.yildiz.edu.tr"))
				.andExpect(jsonPath("$.data[1].restored").value(false));
	}

	@Test
	void theCellsChangedInATimeRangeAreSaidOnceWithTheirColourNow() throws Exception {
		place(20, 20, RED);
		place(20, 20, BLUE);
		place(21, 20, GREEN);
		database.update("UPDATE pixel_logs SET placed_at = now() - interval '3 hours' WHERE pixel_id = (SELECT id FROM pixels WHERE x = 21)");
		long now = System.currentTimeMillis() / 1000;

		changedBetween(now - 3600, now + 5)
				.andExpect(jsonPath("$.data.length()").value(1))
				.andExpect(jsonPath("$.data[0].x").value(20))
				.andExpect(jsonPath("$.data[0].y").value(20))
				.andExpect(jsonPath("$.data[0].color").value(BLUE));
		changedBetween(now - 60, now - 30)
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value("no_pixels_found"));

		// A canvas that lost its connection learns of cells brought back meanwhile.
		database.update("UPDATE pixel_logs SET placed_at = placed_at - interval '3 hours'");
		bringBack(20, 20, 20, 20);
		changedBetween(now - 3600, now + 5)
				.andExpect(jsonPath("$.data.length()").value(1))
				.andExpect(jsonPath("$.data[0].color").value(RED));
	}

	@Test
	void aRangeLongerThanADayIsAnsweredWithTheWholeCanvas() throws Exception {
		place(30, 30, RED);
		// Painted before the placements were logged.
		database.update("INSERT INTO pixels (x, y, color) VALUES (31, 30, ?)", BLUE);

		for (long end : new long[]{System.currentTimeMillis() / 1000, Long.MAX_VALUE}) {
			changedBetween(0, end)
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.success").value(true))
					.andExpect(jsonPath("$.data.length()").value(2));
		}
	}

	// A full canvas with two placements a cell, as large as the log of a busy event.
	@Test
	void neitherQueryReadsTheWholeLog() throws Exception {
		database.update("INSERT INTO pixels (x, y, color) SELECT x, y, ? FROM generate_series(0, 399) x, generate_series(0, 399) y", RED);
		database.update("INSERT INTO pixel_logs (pixel_id, new_color, placed_at) "
				+ "SELECT p.id, CASE n WHEN 1 THEN ? ELSE ? END, now() - random() * interval '15 days' - (2 - n) * interval '15 days' "
				+ "FROM generate_series(1, 2) n, pixels p", BLUE, RED);
		database.execute("ANALYZE pixels, pixel_logs");
		String bringBack = PixelDao.class.getMethod("bringBackPreviousPixels", int.class, int.class, int.class, int.class, Date.class, int.class, String.class)
				.getAnnotation(Query.class).value();

		assertThat(planOf(bringBack, Map.of("startX", 100, "endX", 119, "startY", 100, "endY", 149, "askedAt", new Timestamp(System.currentTimeMillis()), "userId", database.queryForObject("SELECT min(id) FROM users", Integer.class), "placerIp", "192.0.2.1")))
				.contains("pixel_logs_pixel_id_placed_at_idx").doesNotContain("Seq Scan on pixel_logs");
		assertThat(planOf("SELECT p.x, p.y, p.color FROM pixels p WHERE p.id IN (SELECT l.pixel_id FROM pixel_logs l "
				+ "WHERE l.placed_at BETWEEN now() - interval '1 hour' AND now())", Map.of()))
				.contains("pixel_logs_placed_at_idx").doesNotContain("Seq Scan on pixel_logs");
	}

	private String planOf(String query, Map<String, ?> parameters) {
		String plan = String.join("\n", new NamedParameterJdbcTemplate(database)
				.queryForList("EXPLAIN (ANALYZE, BUFFERS OFF) " + query, parameters, String.class));
		LoggerFactory.getLogger(getClass()).info("query plan: {}", plan);
		return plan;
	}

	private ResultActions changedBetween(long start, long end) throws Exception {
		return mockMvc.perform(get("/api/pixels/getPixelsBetweenDates")
				.param("unixStartDate", String.valueOf(start)).param("unixEndDate", String.valueOf(end)));
	}

	private ResultActions bringBack(int startX, int startY, int endX, int endY) throws Exception {
		return mockMvc.perform(post("/api/pixels/bringBackPixels").cookie(admin).contentType(MediaType.APPLICATION_JSON)
				.content("{\"startX\":" + startX + ",\"startY\":" + startY + ",\"endX\":" + endX + ",\"endY\":" + endY + "}"));
	}

	/** Brings back the area 0,0-49,49, does this while the part with the cell waits for it, and then lets it go on. */
	private void bringBackHeldUpAt(int x, int y, Runnable meanwhile) throws Exception {
		try (Connection connection = dataSource.getConnection()) {
			connection.setAutoCommit(false);
			try (var row = connection.createStatement()) {
				row.executeQuery("SELECT id FROM pixels WHERE x = " + x + " AND y = " + y + " FOR UPDATE");
			}
			var broughtBack = CompletableFuture.supplyAsync(() -> {
				try {
					return bringBack(0, 0, 49, 49).andReturn().getResponse().getStatus();
				} catch (Exception e) {
					throw new IllegalStateException(e);
				}
			});
			waitUntilSomeoneWaits();
			meanwhile.run();
			connection.commit();
			assertThat(broughtBack.get(30, TimeUnit.SECONDS)).isEqualTo(200);
		}
	}

	private List<FillDto> shownFills() {
		var fills = ArgumentCaptor.forClass(Object.class);
		verify(broadcasts, atLeast(1)).convertAndSend(eq("/topic/fill"), fills.capture());
		return fills.getAllValues().stream().map(FillDto.class::cast).toList();
	}

	/** As a person's pixel is written, one second after the one before. */
	private void place(int x, int y, String colour) {
		if (database.update("UPDATE pixels SET color = ? WHERE x = ? AND y = ?", colour, x, y) == 0) {
			database.update("INSERT INTO pixels (x, y, color) VALUES (?, ?, ?)", x, y, colour);
		}
		placed += 1000;
		// What this test's calls logged at the real time moves an hour back: this pixel comes after it and
		// still lies in the past.
		if (database.queryForObject("SELECT count(*) FROM pixel_logs WHERE placed_at >= ?", Integer.class, new Timestamp(placed)) > 0) {
			database.update("UPDATE pixel_logs SET placed_at = placed_at - interval '1 hour'");
		}
		database.update("INSERT INTO pixel_logs (pixel_id, new_color, placed_at) SELECT id, ?, ? FROM pixels WHERE x = ? AND y = ?",
				colour, new Timestamp(placed), x, y);
	}

	private void log(String colour) {
		placed += 1000;
		database.update("INSERT INTO pixel_logs (pixel_id, new_color, placed_at) SELECT id, ?, ? FROM pixels", colour, new Timestamp(placed));
	}

	private String colour(int x, int y) {
		return database.queryForObject("SELECT color FROM pixels WHERE x = ? AND y = ?", String.class, x, y);
	}

	private void waitUntilSomeoneWaits() {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
		// Only this database: the server has the other contexts' too.
		while (database.queryForObject("SELECT count(*) FROM pg_locks JOIN pg_stat_activity USING (pid) "
				+ "WHERE NOT granted AND datname = current_database()", Integer.class) == 0) {
			assertThat(System.nanoTime()).as("bringing the area back should wait for the open transaction").isLessThan(deadline);
			Thread.onSpinWait();
		}
	}
}
