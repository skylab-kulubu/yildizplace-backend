package com.weblab.rplace.weblab.rplace;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The API description (OpenAPI 3) is public at /v3/api-docs, for the platform's API page; there is no Swagger UI. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainer.class)
@ActiveProfiles("test")
class OpenApiTests {

	@Autowired
	private MockMvc mockMvc;

	@Test
	void theApiDescriptionIsPublicAndListsTheEndpoints() throws Exception {
		mockMvc.perform(get("/v3/api-docs"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.openapi").value("3.0.1"))
				.andExpect(jsonPath("$.info.title").value("YıldızPlace API"))
				.andExpect(jsonPath("$.paths['/api/auth/session']").exists())
				.andExpect(jsonPath("$.paths['/api/users/register']").exists())
				.andExpect(jsonPath("$.paths['/api/users/register'].post.description").value(allOf(
						containsString("PLACE_LOGIN_LINKS_PER_IP_PER_HOUR"), containsString("PLACE_LOGIN_LINKS_PER_TEN_MINUTES"),
						containsString("PLACE_LOGIN_LINKS_PER_DAY"))))
				.andExpect(jsonPath("$.paths['/api/finalPixels']").exists())
				// Only the getter's name: UserToken's constructor parameter is not a property.
				.andExpect(jsonPath("$.components.schemas.UserToken.properties.used").exists())
				.andExpect(jsonPath("$.components.schemas.UserToken.properties.isUsed").doesNotExist());
	}

	@Test
	void thereIsNoSwaggerUi() throws Exception {
		mockMvc.perform(get("/swagger-ui/index.html")).andExpect(status().is4xxClientError());
	}
}
