package com.weblab.rplace.weblab.rplace.core.observability;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.opentelemetry.autoconfigure.OpenTelemetryEnvironmentVariableEnvironmentPostProcessor;
import org.springframework.core.env.StandardEnvironment;

import java.util.function.Supplier;

/**
 * Run in a child JVM by TracingConfigTests: what Spring Boot's own OpenTelemetry variable
 * mapping makes of this process's OTEL_* environment variables.
 */
public final class OtelVariablesProbe {

    private OtelVariablesProbe() {
    }

    public static void main(String[] args) {
        StandardEnvironment environment = new StandardEnvironment();
        new OpenTelemetryEnvironmentVariableEnvironmentPostProcessor(Supplier::get)
                .postProcessEnvironment(environment, new SpringApplication());
        System.out.println("endpoint=" + environment.getProperty("management.opentelemetry.tracing.export.otlp.endpoint")
                + " sampler=" + environment.getProperty("management.opentelemetry.tracing.sampler"));
    }
}
