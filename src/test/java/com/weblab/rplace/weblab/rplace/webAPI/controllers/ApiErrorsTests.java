package com.weblab.rplace.weblab.rplace.webAPI.controllers;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Requests that fail outside a service's result (ApiErrors). */
@ExtendWith(OutputCaptureExtension.class)
class ApiErrorsTests {

	private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new Endpoints()).setControllerAdvice(new ApiErrors()).build();

	@Test
	void aMissingParameterIsNamed() throws Exception {
		mockMvc.perform(get("/cell").param("x", "1"))
				.andExpect(status().isBadRequest())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.status").value(400))
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.message").isNotEmpty())
				.andExpect(jsonPath("$.code").value("param_missing"))
				.andExpect(jsonPath("$.param").value("y"));
	}

	@Test
	void aParameterOfTheWrongTypeIsNamed() throws Exception {
		mockMvc.perform(get("/cell").param("x", "1").param("y", "two"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("param_invalid"))
				.andExpect(jsonPath("$.param").value("y"));
	}

	@Test
	void aBrokenBodyIsRequestMalformed() throws Exception {
		mockMvc.perform(post("/cell").contentType(MediaType.APPLICATION_JSON).content("{\"x\":"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value("request_malformed"));
	}

	@Test
	void aWrongMethodIsStillA405() throws Exception {
		mockMvc.perform(post("/broken"))
				.andExpect(status().isMethodNotAllowed())
				.andExpect(jsonPath("$.code").value("method_not_allowed"));
	}

	@Test
	void anUnexpectedErrorSaysNothingAboutItsCauseAndIsLogged(CapturedOutput log) throws Exception {
		String body = mockMvc.perform(get("/broken"))
				.andExpect(status().isInternalServerError())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value("internal_error"))
				.andReturn().getResponse().getContentAsString();

		assertThat(body).doesNotContain("inner detail").doesNotContain("IllegalStateException");
		assertThat(log.getAll()).contains("inner detail");
	}

	@RestController
	static class Endpoints {

		@GetMapping("/cell")
		int cell(@RequestParam("x") int x, @RequestParam("y") int y) {
			return x + y;
		}

		@PostMapping("/cell")
		int cell(@RequestBody Map<String, Integer> cell) {
			return cell.size();
		}

		@GetMapping("/broken")
		int broken() {
			throw new IllegalStateException("inner detail");
		}
	}
}
