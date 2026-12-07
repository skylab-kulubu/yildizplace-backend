package com.weblab.rplace.weblab.rplace.core.observability;

import jakarta.servlet.AsyncEvent;
import jakarta.servlet.AsyncListener;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.slf4j.event.Level;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Every request has an id: the X-Request-Id it came with when that is 1 to 128 of
 * [A-Za-z0-9._-] (anything else could forge log lines), otherwise a new one. It is
 * written back on the response, put in the log context as request_id and sent on
 * the Keycloak token request (TraceHeaders).
 *
 * <p>Each request ends with one access line: method, route (the matched pattern, never
 * the raw path or the query; unmatched when no controller matched), status and
 * duration_ms; at ERROR for a 5xx. An async request (SockJS HTTP transports) writes it
 * when it completes. The health check writes none (the management port's metrics run
 * outside this application context's filters). It runs just inside
 * the HTTP observation filter (HIGHEST_PRECEDENCE + 1), so its lines carry the request's
 * trace_id and span_id.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 2)
public class RequestIdFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Request-Id";

    public static final String MDC_KEY = "request_id";

    static final String UNMATCHED = "unmatched";

    // Spring Boot's static resource handler: the pattern of a request no controller matched.
    private static final String RESOURCE_PATTERN = "/**";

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
                    if (!thrown && request.isAsyncStarted()) {
                        request.getAsyncContext().addListener(
                                new AccessLineOnCompletion(request, response, start, MDC.getCopyOfContextMap()));
                    } else {
                        access(request, thrown ? 500 : response.getStatus(), start);
                    }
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
        return !path.equals("/health");
    }

    private static void access(HttpServletRequest request, int status, long start) {
        Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        String route = pattern instanceof String matched && !matched.isEmpty() && !matched.equals(RESOURCE_PATTERN)
                ? matched : UNMATCHED;
        long durationMs = (System.nanoTime() - start) / 1_000_000;
        // Key-value pairs become the line's fields (PlaceLogFormat); msg repeats them for a reader.
        log.atLevel(status >= 500 ? Level.ERROR : Level.INFO)
                .addKeyValue("method", request.getMethod())
                .addKeyValue("route", route)
                .addKeyValue("status", status)
                .addKeyValue("duration_ms", durationMs)
                .log("method={} route={} status={} duration_ms={}", request.getMethod(), route, status, durationMs);
    }

    /** The access line of an async request, with the request's log context, once it has completed. */
    private record AccessLineOnCompletion(HttpServletRequest request, HttpServletResponse response, long start,
                                          Map<String, String> context) implements AsyncListener {

        @Override
        public void onComplete(AsyncEvent event) {
            Map<String, String> previous = MDC.getCopyOfContextMap();
            if (context != null) {
                MDC.setContextMap(context);
            }
            try {
                access(request, response.getStatus(), start);
            } finally {
                if (previous != null) {
                    MDC.setContextMap(previous);
                } else {
                    MDC.clear();
                }
            }
        }

        @Override
        public void onTimeout(AsyncEvent event) {
        }

        @Override
        public void onError(AsyncEvent event) {
        }

        @Override
        public void onStartAsync(AsyncEvent event) {
            event.getAsyncContext().addListener(this);
        }
    }
}
