package com.weblab.rplace.weblab.rplace.core.observability;

import io.micrometer.observation.ObservationPredicate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.observation.ServerRequestObservationContext;

/**
 * Traces are Spring Boot's own (Micrometer Tracing over OpenTelemetry), set in
 * application.properties; Spring Boot reads the standard OpenTelemetry variables itself
 * (OTEL_EXPORTER_OTLP_ENDPOINT and OTEL_EXPORTER_OTLP_TRACES_ENDPOINT, OTEL_RESOURCE_ATTRIBUTES,
 * OTEL_SERVICE_NAME, OTEL_TRACES_SAMPLER, OTEL_PROPAGATORS, OTEL_SDK_DISABLED, ...). Without an
 * endpoint there is no span exporter: nothing connects anywhere; traceparent and the log context
 * still work. This adds only what Spring Boot has no setting for.
 */
@Configuration(proxyBeanMethods = false)
public class TracingConfig {

    /**
     * GET /health (polled every few seconds) is neither traced nor counted in
     * http_server_requests_seconds; it writes no access line either (RequestIdFilter).
     */
    @Bean
    ObservationPredicate healthCheckIsNotObserved() {
        return (name, context) -> !(context instanceof ServerRequestObservationContext server
                && "/health".equals(server.getCarrier().getRequestURI()));
    }
}
