package com.weblab.rplace.weblab.rplace;

import jakarta.servlet.http.Cookie;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.ResultMatcher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Calls to the rest of Place's API that tests use to see whether a session works. */
final class PlaceApi {

	private PlaceApi() {
	}

	/**
	 * Placing a pixel needs a logged-in user: 403 without one. With a session the
	 * request gets through (sessionWorks) and is then refused for its made-up Turnstile token.
	 */
	static ResultActions placeAPixelWith(MockMvc mockMvc, Cookie userToken) throws Exception {
		return mockMvc.perform(post("/api/pixels/addProtectedPixel")
				.cookie(userToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"color\":\"#ffffff\",\"number\":0,\"token\":\"not-a-turnstile-token\"}"));
	}

	/** The same, from a browser at this address as Traefik in front of Place reports it. */
	static ResultActions placeAPixelWith(MockMvc mockMvc, Cookie userToken, String clientIp) throws Exception {
		return mockMvc.perform(post("/api/pixels/addProtectedPixel")
				.cookie(userToken)
				.with(TraefikProxy.forwarding(clientIp))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"color\":\"#ffffff\",\"number\":0,\"token\":\"not-a-turnstile-token\"}"));
	}

	/** The request got past the login: neither 401 nor 403. */
	static ResultMatcher sessionWorks() {
		return result -> assertThat(result.getResponse().getStatus()).isNotIn(401, 403);
	}

	/** The cell as the frontend sends it, an unsigned 32-bit number; PixelManager unpacks it with the same 10-second window. */
	static long packed(int x, int y) {
		int window = (int) (System.currentTimeMillis() / 1000L / 10);
		return ((0xA5 << 24 | x << 12 | y) ^ 68524471 ^ (window * (int) 2654435761L)) & 0xFFFFFFFFL;
	}

}
