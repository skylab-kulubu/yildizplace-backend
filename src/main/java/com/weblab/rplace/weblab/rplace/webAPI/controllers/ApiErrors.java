package com.weblab.rplace.weblab.rplace.webAPI.controllers;

import com.weblab.rplace.weblab.rplace.business.constants.Messages;
import com.weblab.rplace.weblab.rplace.core.utilities.results.ErrorCodes;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.filter.ServerHttpObservationFilter;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import org.springframework.web.util.DisconnectedClientHelper;

/**
 * The answer to a request that failed before or outside a service's Result: a problem detail
 * (RFC 9457) that also carries the fields of a Result, so a client reads every failure the same
 * way: {"title":...,"status":400,"success":false,"message":...,"code":"param_missing","param":"x"}.
 */
@RestControllerAdvice
public class ApiErrors extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiErrors.class);

    // Everything Spring MVC refuses itself comes through here.
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception e, Object body, HttpHeaders headers,
                                                             HttpStatusCode status, WebRequest request) {
        ResponseEntity<Object> answer = super.handleExceptionInternal(e, body, headers, status, request);
        if (answer != null && answer.getBody() instanceof ProblemDetail problem) {
            describe(problem, e, status);
        }
        return answer;
    }

    // The cause goes to the log only.
    @ExceptionHandler(Exception.class)
    ResponseEntity<Object> unexpected(Exception e, HttpServletRequest request) throws Exception {
        if (e instanceof AccessDeniedException || e instanceof AuthenticationException) {
            throw e; // Spring Security answers these.
        }
        if (DisconnectedClientHelper.isClientDisconnectedException(e)) {
            return null; // Nobody is there to read an answer.
        }
        log.error("unexpected error", e);
        // Handled here, so the trace and the metrics would not see it by themselves.
        ServerHttpObservationFilter.findObservationContext(request).ifPresent(context -> context.setError(e));
        ProblemDetail problem = ProblemDetail.forStatus(HttpStatus.INTERNAL_SERVER_ERROR);
        describe(problem, e, HttpStatus.INTERNAL_SERVER_ERROR);
        return ResponseEntity.internalServerError().body(problem);
    }

    private static void describe(ProblemDetail problem, Exception e, HttpStatusCode status) {
        if (e instanceof MissingServletRequestParameterException missing) {
            describe(problem, ErrorCodes.PARAM_MISSING, Messages.paramMissing);
            problem.setProperty("param", missing.getParameterName());
        } else if (e instanceof MethodArgumentTypeMismatchException mismatch) {
            describe(problem, ErrorCodes.PARAM_INVALID, Messages.paramInvalid);
            problem.setProperty("param", mismatch.getName());
        } else if (e instanceof TypeMismatchException) {
            describe(problem, ErrorCodes.PARAM_INVALID, Messages.paramInvalid);
        } else if (e instanceof HttpMessageNotReadableException) {
            describe(problem, ErrorCodes.REQUEST_MALFORMED, Messages.requestMalformed);
        } else if (e instanceof HttpRequestMethodNotSupportedException) {
            describe(problem, ErrorCodes.METHOD_NOT_ALLOWED, Messages.methodNotAllowed);
        } else if (status.value() == HttpStatus.NOT_FOUND.value()) {
            describe(problem, ErrorCodes.NOT_FOUND, Messages.notFound);
        } else if (status.is5xxServerError()) {
            describe(problem, ErrorCodes.INTERNAL_ERROR, Messages.internalError);
        } else {
            describe(problem, ErrorCodes.REQUEST_INVALID, Messages.requestInvalid);
        }
    }

    private static void describe(ProblemDetail problem, String code, String message) {
        problem.setProperty("success", false);
        problem.setProperty("message", message);
        problem.setProperty("code", code);
    }
}
