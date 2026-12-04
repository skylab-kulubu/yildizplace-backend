package com.weblab.rplace.weblab.rplace.core.security.eskylab;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** The mailed login link goes to PLACE_FRONTEND_URL, production's frontend when it is blank. */
class FrontendTests {

	@Test
	void theLoginLinkUsesTheConfiguredFrontend() {
		assertThat(new Frontend("https://place.test").loginLink("abc_-="))
				.isEqualTo("https://place.test/play?token=abc_-=");
	}

	@Test
	void aTrailingSlashDoesNotDoubleTheSlash() {
		assertThat(new Frontend(" https://place.test/ ").loginLink("t"))
				.isEqualTo("https://place.test/play?token=t");
	}

	@Test
	void withoutAFrontendTheLinkGoesToProduction() {
		assertThat(new Frontend("").loginLink("t"))
				.isEqualTo("https://place.yildizskylab.com/play?token=t");
	}
}
