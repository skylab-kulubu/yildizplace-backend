package com.weblab.rplace.weblab.rplace.core.observability;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

import static net.logstash.logback.argument.StructuredArguments.kv;

/**
 * Every request has an id: the X-Request-Id it came with when that is 1 to 128 of
 * [A-Za-z0-9._-] (anything else could forge log lines), otherwise a new one. It is
 * written back on the response, put in the log context as request_id and sent on
 * outgoing calls (RequestIdInterceptor, TraceHeaders).
 *
 * <p>Each request ends with one access line: method, route (the matched pattern, never
 * the raw path or the query), status and duration_ms; at ERROR for a 5xx. The health
 * check and the actuator write none. It runs just inside the HTTP observation filter
 * (HIGHEST_PRECEDENCE + 1), so its lines carry the request's trace_id and span_id.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 2)
public class RequestIdFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Request-Id";

    public static final String MDC_KEY = "request_id";

    static final String UNMATCHED = "unmatched";

    private static final Pattern VALID = Pattern.compile("[A-Za-z0-9._-]{1,128}");

    private static final Logger log = LoggerFactory.getLogger(RequestIdFilter.class);

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String id = accepted(request.getHeader(HEADER));
        response.setHeader(HEADER, id);
        MDC.put(MDC_KEY, id);
        long start = System.nanoTime();
        boolean thrown = false;
        try {
            chain.doFilter(request, response);
        } catch (IOException | ServletException | RuntimeException | Error e) {
            thrown = true;
            throw e;
        } finally {
            try {
                if (writesAccessLine(request)) {
                    access(request, thrown ? 500 : response.getStatus(), (System.nanoTime() - start) / 1_000_000);
                }
            } finally {
                MDC.remove(MDC_KEY);
            }
        }
    }

    /** The incoming id when it is safe to log, otherwise a new random one. */
    static String accepted(String incoming) {
        if (incoming != null && VALID.matcher(incoming).matches()) {
            return incoming;
        }
        return UUID.randomUUID().toString();
    }

    private static boolean writesAccessLine(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return !path.equals("/health") && !path.equals("/actuator") && !path.startsWith("/actuator/");
    }

    private static void access(HttpServletRequest request, int status, long durationMillis) {
        Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        String route = pattern instanceof String matched && !matched.isEmpty() ? matched : UNMATCHED;
        Object[] fields = {kv("method", request.getMethod()), kv("route", route), kv("status", status),
                kv("duration_ms", durationMillis)};
        if (status >= 500) {
            log.error("{} {} {} {}", fields);
        } else {
            log.info("{} {} {} {}", fields);
        }
    }
}
