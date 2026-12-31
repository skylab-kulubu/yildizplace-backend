package com.weblab.rplace.weblab.rplace.webAPI.controllers;

import com.weblab.rplace.weblab.rplace.core.utilities.results.ErrorCodes;
import com.weblab.rplace.weblab.rplace.core.utilities.results.Result;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.Map;

import static java.util.Map.entry;

/** A service's result as an HTTP answer: 200 when it succeeded, otherwise the status of its code. */
final class Answers {

    // 403 is kept for who may do this (ban, closed login), never for a request that can be sent again.
    private static final Map<String, HttpStatus> STATUS = Map.ofEntries(
            entry(ErrorCodes.NO_PIXELS_FOUND, HttpStatus.OK),

            entry(ErrorCodes.INVALID_SCHOOL_MAIL, HttpStatus.BAD_REQUEST),
            entry(ErrorCodes.LOGIN_LINK_INVALID, HttpStatus.BAD_REQUEST),
            entry(ErrorCodes.COLOR_INVALID, HttpStatus.BAD_REQUEST),
            entry(ErrorCodes.PIXEL_OUTSIDE_CANVAS, HttpStatus.BAD_REQUEST),
            entry(ErrorCodes.PIXEL_REQUEST_INVALID, HttpStatus.BAD_REQUEST),
            entry(ErrorCodes.FILL_AREA_INVALID, HttpStatus.BAD_REQUEST),
            entry(ErrorCodes.FINAL_PIXELS_INVALID, HttpStatus.BAD_REQUEST),
            entry(ErrorCodes.TURNSTILE_FAILED, HttpStatus.BAD_REQUEST),
            entry(ErrorCodes.TURNSTILE_EXPIRED, HttpStatus.BAD_REQUEST),
            entry(ErrorCodes.TURNSTILE_MISMATCH, HttpStatus.BAD_REQUEST),
            entry(ErrorCodes.CANNOT_BAN_SELF, HttpStatus.BAD_REQUEST),
            entry(ErrorCodes.CANNOT_BAN_ADMIN, HttpStatus.FORBIDDEN),
            entry(ErrorCodes.WHITELIST_LIFECYCLE_INVALID, HttpStatus.BAD_REQUEST),

            entry(ErrorCodes.SESSION_ENDED, HttpStatus.UNAUTHORIZED),
            entry(ErrorCodes.SESSION_NOT_FOUND, HttpStatus.UNAUTHORIZED),

            entry(ErrorCodes.BANNED, HttpStatus.FORBIDDEN),
            entry(ErrorCodes.MAIL_LOGIN_CLOSED, HttpStatus.FORBIDDEN),
            entry(ErrorCodes.SCHOOL_MAIL_REQUIRED, HttpStatus.FORBIDDEN),
            entry(ErrorCodes.OTHER_ORIGIN, HttpStatus.FORBIDDEN),

            entry(ErrorCodes.USER_NOT_FOUND, HttpStatus.NOT_FOUND),
            entry(ErrorCodes.TOKEN_NOT_FOUND, HttpStatus.NOT_FOUND),
            entry(ErrorCodes.PIXEL_NOT_FOUND, HttpStatus.NOT_FOUND),
            entry(ErrorCodes.FINAL_PIXEL_NOT_FOUND, HttpStatus.NOT_FOUND),
            entry(ErrorCodes.USER_NOT_BANNED, HttpStatus.NOT_FOUND),
            entry(ErrorCodes.IP_NOT_BANNED, HttpStatus.NOT_FOUND),
            entry(ErrorCodes.WHITELIST_ENTRY_NOT_FOUND, HttpStatus.NOT_FOUND),

            entry(ErrorCodes.USER_ALREADY_BANNED, HttpStatus.CONFLICT),
            entry(ErrorCodes.IP_ALREADY_BANNED, HttpStatus.CONFLICT),
            entry(ErrorCodes.WHITELIST_RESTORE_CONFLICT, HttpStatus.CONFLICT),

            entry(ErrorCodes.RATE_LIMITED, HttpStatus.TOO_MANY_REQUESTS),
            entry(ErrorCodes.PIXEL_COOLDOWN, HttpStatus.TOO_MANY_REQUESTS),

            entry(ErrorCodes.MAIL_NOT_SENT, HttpStatus.SERVICE_UNAVAILABLE),
            entry(ErrorCodes.ESKYLAB_LOGIN_NOT_CONFIGURED, HttpStatus.SERVICE_UNAVAILABLE));

    private Answers() {
    }

    static <R extends Result> ResponseEntity<R> of(R result) {
        return ResponseEntity.status(result.isSuccess() ? HttpStatus.OK : statusOf(result.getCode())).body(result);
    }

    static HttpStatus statusOf(String code) {
        return code == null ? HttpStatus.BAD_REQUEST : STATUS.getOrDefault(code, HttpStatus.BAD_REQUEST);
    }
}
