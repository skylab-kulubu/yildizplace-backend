package com.weblab.rplace.weblab.rplace.core.utilities.turnstile;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseCreator;
import org.springframework.web.client.RestClient;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** A check Cloudflare could not answer leaves a warning without the token or the secret; a plain refusal does not. */
@ExtendWith(OutputCaptureExtension.class)
class TurnstileServiceTests {

	@Test
	void anErrorAnswerIsLoggedWithItsStatusOnly(CapturedOutput output) {
		assertThat(verify(withStatus(HttpStatus.SERVICE_UNAVAILABLE).body("body-with-person-token"))).isFalse();

		assertThat(output).contains("turnstile check failed: ServiceUnavailable status=503")
				.doesNotContain("person-token").doesNotContain("turnstile-secret");
	}

	@Test
	void anUnreachableCloudflareIsLogged(CapturedOutput output) {
		assertThat(verify(withException(new IOException("person-token")))).isFalse();

		assertThat(output).contains("turnstile check failed: ResourceAccessException")
				.doesNotContain("person-token").doesNotContain("turnstile-secret");
	}

	@Test
	void aRefusedAnswerIsNotAnError(CapturedOutput output) {
		assertThat(verify(withSuccess("{\"success\":false}", MediaType.APPLICATION_JSON))).isFalse();

		assertThat(output).doesNotContain("turnstile check failed");
	}

	private static boolean verify(ResponseCreator answer) {
		RestClient.Builder builder = RestClient.builder();
		MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
		server.expect(requestTo("https://challenges.cloudflare.com/turnstile/v0/siteverify")).andRespond(answer);
		return new TurnstileService("turnstile-secret", builder).verifyToken("person-token");
	}

}
