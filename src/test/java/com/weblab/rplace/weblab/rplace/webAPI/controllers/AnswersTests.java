package com.weblab.rplace.weblab.rplace.webAPI.controllers;

import com.weblab.rplace.weblab.rplace.core.utilities.results.ErrorCodes;
import com.weblab.rplace.weblab.rplace.core.utilities.results.ErrorResult;
import com.weblab.rplace.weblab.rplace.core.utilities.results.SuccessResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/** The HTTP status of a service's result (Answers). */
class AnswersTests {

	@ParameterizedTest
	@CsvSource({
			ErrorCodes.COLOR_INVALID + ",400",
			ErrorCodes.TURNSTILE_MISMATCH + ",400",
			ErrorCodes.SESSION_NOT_FOUND + ",401",
			ErrorCodes.BANNED + ",403",
			ErrorCodes.SCHOOL_MAIL_REQUIRED + ",403",
			ErrorCodes.USER_NOT_FOUND + ",404",
			ErrorCodes.IP_ALREADY_BANNED + ",409",
			ErrorCodes.PIXEL_COOLDOWN + ",429",
			ErrorCodes.RATE_LIMITED + ",429",
			ErrorCodes.MAIL_NOT_SENT + ",503",
			// The frontend asks for the pixels it missed; "none" is an answer.
			ErrorCodes.NO_PIXELS_FOUND + ",200",
	})
	void aRefusalHasTheStatusOfItsCode(String code, int status) {
		var answer = Answers.of(new ErrorResult("message", code));

		assertThat(answer.getStatusCode().value()).isEqualTo(status);
		assertThat(answer.getBody().getCode()).isEqualTo(code);
	}

	@Test
	void aRefusalWithoutACodeIsA400() {
		assertThat(Answers.of(new ErrorResult("message")).getStatusCode().value()).isEqualTo(400);
	}

	@Test
	void aSuccessIsA200() {
		assertThat(Answers.of(new SuccessResult("message")).getStatusCode().value()).isEqualTo(200);
	}
}
