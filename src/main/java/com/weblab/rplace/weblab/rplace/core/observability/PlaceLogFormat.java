package com.weblab.rplace.weblab.rplace.core.observability;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.pattern.ThrowableProxyConverter;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxy;
import org.slf4j.event.KeyValuePair;
import org.springframework.boot.json.JsonWriter;
import org.springframework.boot.logging.StackTracePrinter;
import org.springframework.boot.logging.structured.JsonWriterStructuredLogFormatter;
import org.springframework.boot.logging.structured.StructuredLoggingJsonMembersCustomizer;
import org.springframework.core.env.Environment;

import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * The platform's JSON log line (README, "Loglar ve izler"), as a Spring Boot structured
 * logging format (logging.structured.format.console in application.properties): one object
 * per line with time (UTC, ms), level (debug, info, warn, error), msg, service
 * (spring.application.name, from OTEL_SERVICE_NAME) and logger; request_id, trace_id and
 * span_id when the log context has them (no other context value); the key-value pairs of
 * the SLF4J fluent API (the access line's method, route, status, duration_ms) as fields;
 * stack_trace on an error with an exception.
 */
public class PlaceLogFormat extends JsonWriterStructuredLogFormatter<ILoggingEvent> {

    /** The log context keys a line carries; Micrometer Tracing writes trace_id and span_id (application.properties). */
    static final List<String> CONTEXT_KEYS = List.of(RequestIdFilter.MDC_KEY, "trace_id", "span_id");

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'")
            .withZone(ZoneOffset.UTC);

    /** Created by Spring Boot's logging system; logging.structured.json.* (customizer) still applies. */
    public PlaceLogFormat(Environment environment, StackTracePrinter stackTracePrinter,
                          ThrowableProxyConverter throwableProxyConverter,
                          StructuredLoggingJsonMembersCustomizer<?> customizer) {
        super(members -> members(members, environment.getProperty("spring.application.name", "place"),
                stackTracePrinter, throwableProxyConverter), customizer);
    }

    private static void members(JsonWriter.Members<ILoggingEvent> members, String service,
                                StackTracePrinter stackTracePrinter, ThrowableProxyConverter throwableProxyConverter) {
        members.add("time", ILoggingEvent::getInstant).as(TIME::format);
        members.add("level", ILoggingEvent::getLevel).as(PlaceLogFormat::level);
        members.add("msg", ILoggingEvent::getFormattedMessage);
        members.add("service", service);
        members.add("logger", ILoggingEvent::getLoggerName);
        for (String key : CONTEXT_KEYS) {
            members.add(key, (ILoggingEvent event) -> contextValue(event, key)).whenNotNull();
        }
        members.add().usingPairs(PlaceLogFormat::keyValuePairs);
        members.add("stack_trace", (ILoggingEvent event) -> event)
                .whenNotNull(event -> event == null ? null : event.getThrowableProxy())
                .as(event -> stackTrace(event, stackTracePrinter, throwableProxyConverter));
    }

    /** The platform's level names; TRACE counts as debug. */
    static String level(Level level) {
        return switch (level.toInt()) {
            case Level.ERROR_INT -> "error";
            case Level.WARN_INT -> "warn";
            case Level.INFO_INT -> "info";
            default -> "debug";
        };
    }

    private static String contextValue(ILoggingEvent event, String key) {
        Map<String, String> context = event.getMDCPropertyMap();
        return context == null ? null : context.get(key);
    }

    private static void keyValuePairs(ILoggingEvent event, BiConsumer<String, Object> pairs) {
        List<KeyValuePair> keyValuePairs = event.getKeyValuePairs();
        if (keyValuePairs != null) {
            keyValuePairs.forEach(pair -> pairs.accept(pair.key, pair.value));
        }
    }

    private static String stackTrace(ILoggingEvent event, StackTracePrinter stackTracePrinter,
                                     ThrowableProxyConverter throwableProxyConverter) {
        if (stackTracePrinter != null && event.getThrowableProxy() instanceof ThrowableProxy proxy) {
            return stackTracePrinter.printStackTraceToString(proxy.getThrowable());
        }
        return throwableProxyConverter.convert(event);
    }
}
