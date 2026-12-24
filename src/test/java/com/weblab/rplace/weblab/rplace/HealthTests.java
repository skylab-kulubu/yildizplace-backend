package com.weblab.rplace.weblab.rplace;

import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** GET /health is public and reaches the database: 200 with the test Postgres up. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainer.class)
@ActiveProfiles("test")
class HealthTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private HikariDataSource dataSource;

	@Test
	void healthNeedsNoSessionAndReachesTheDatabase() throws Exception {
		mockMvc.perform(get("/health"))
				.andExpect(status().isOk())
				.andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(content().json("{\"status\":\"ok\"}", true));
	}

	// Every connection of the application's pool is taken, as when many requests wait for a slow mail server.
	@Test
	void aFullPoolIsNotAnUnhealthyApplication() throws Exception {
		List<Connection> taken = new ArrayList<>();
		try {
			for (int i = 0; i < dataSource.getMaximumPoolSize(); i++) {
				taken.add(dataSource.getConnection());
			}

			mockMvc.perform(get("/health")).andExpect(status().isOk());
			mockMvc.perform(get("/health")).andExpect(status().isOk());
		} finally {
			for (Connection connection : taken) {
				connection.close();
			}
		}
	}

	@Test
	void onlyGetIsPublic() throws Exception {
		mockMvc.perform(post("/health")).andExpect(status().is4xxClientError());
	}
}
