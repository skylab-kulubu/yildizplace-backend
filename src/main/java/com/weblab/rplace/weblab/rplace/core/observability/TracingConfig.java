package com.weblab.rplace.weblab.rplace.core.observability;

import io.micrometer.observation.ObservationPredicate;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.common.AttributesBuilder;
import io.opentelemetry.sdk.resources.Resource;
import org.springframework.boot.actuate.autoconfigure.tracing.SdkTracerProviderBuilderCustomizer;
import org.springframework.boot.actuate.autoconfigure.tracing.otlp.OtlpTracingConnectionDetails;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.type.AnnotatedTypeMetadata;
import org.springframework.http.server.observation.ServerRequestObservationContext;
import org.springframework.util.StringUtils;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

/**
 * Traces with the standard OpenTelemetry variables, which Spring Boot 3.3 does not read
 * by itself (application.properties maps OTEL_SERVICE_NAME to the service name):
 *
 * <ul>
 * <li>OTEL_EXPORTER_OTLP_TRACES_ENDPOINT (as is) or OTEL_EXPORTER_OTLP_ENDPOINT (plus
 * /v1/traces): where spans go over OTLP/HTTP. Neither set (or blank): no exporter bean
 * at all, so nothing ever connects anywhere; traceparent and the log context still work.</li>
 * <li>OTEL_RESOURCE_ATTRIBUTES (key=value,...): added to the spans' resource, e.g.
 * deployment.environment.name=production. service.name stays OTEL_SERVICE_NAME.</li>
 * </ul>
 *
 * Sampling (all), W3C tracecontext only and no baggage are in application.properties;
 * OTEL_TRACES_SAMPLER is not read.
 */
@Configuration(proxyBeanMethods = false)
public class TracingConfig {

    static final String ENDPOINT = "OTEL_EXPORTER_OTLP_ENDPOINT";

    static final String TRACES_ENDPOINT = "OTEL_EXPORTER_OTLP_TRACES_ENDPOINT";

    static final String RESOURCE_ATTRIBUTES = "OTEL_RESOURCE_ATTRIBUTES";

    /** Boot's OTLP span exporter is created only when this bean exists. */
    @Bean
    @Conditional(OtlpEndpointSet.class)
    OtlpTracingConnectionDetails otlpTracingConnectionDetails(Environment environment) {
        String url = tracesUrl(environment.getProperty(TRACES_ENDPOINT), environment.getProperty(ENDPOINT));
        return () -> url;
    }

    @Bean
    SdkTracerProviderBuilderCustomizer resourceAttributesFromEnvironment(Environment environment) {
        Attributes attributes = resourceAttributes(environment.getProperty(RESOURCE_ATTRIBUTES));
        return builder -> {
            if (!attributes.isEmpty()) {
                builder.addResource(Resource.create(attributes));
            }
        };
    }

    /**
     * GET /health (polled every few seconds) is neither traced nor counted in
     * http_server_requests_seconds; it writes no access line either (RequestIdFilter).
     */
    @Bean
    ObservationPredicate healthCheckIsNotObserved() {
        return (name, context) -> !(context instanceof ServerRequestObservationContext server
                && "/health".equals(server.getCarrier().getRequestURI()));
    }

    /** The OTLP/HTTP traces URL: the signal's own endpoint as is, else the base endpoint plus v1/traces. */
    static String tracesUrl(String tracesEndpoint, String endpoint) {
        if (StringUtils.hasText(tracesEndpoint)) {
            return tracesEndpoint.trim();
        }
        String base = endpoint.trim();
        return (base.endsWith("/") ? base : base + "/") + "v1/traces";
    }

    /** OTEL_RESOURCE_ATTRIBUTES: comma-separated key=value pairs, values percent-encoded; others skipped. */
    static Attributes resourceAttributes(String value) {
        AttributesBuilder attributes = Attributes.builder();
        if (!StringUtils.hasText(value)) {
            return attributes.build();
        }
        for (String pair : value.split(",")) {
            int equals = pair.indexOf('=');
            if (equals <= 0) {
                continue;
            }
            String key = pair.substring(0, equals).trim();
            if (key.isEmpty() || key.equals("service.name")) {
                continue;
            }
            try {
                String decoded = URLDecoder.decode(pair.substring(equals + 1).trim().replace("+", "%2B"),
                        StandardCharsets.UTF_8);
                attributes.put(key, decoded);
            } catch (IllegalArgumentException e) {
                // Not percent-encoded properly: skipped, like the OpenTelemetry SDKs do.
            }
        }
        return attributes.build();
    }

    static class OtlpEndpointSet implements Condition {

        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            Environment environment = context.getEnvironment();
            return StringUtils.hasText(environment.getProperty(TRACES_ENDPOINT))
                    || StringUtils.hasText(environment.getProperty(ENDPOINT));
        }
    }
}
