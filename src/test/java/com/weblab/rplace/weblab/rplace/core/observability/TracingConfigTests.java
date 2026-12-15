package com.weblab.rplace.weblab.rplace.core.observability;

import com.weblab.rplace.weblab.rplace.core.utilities.turnstile.TurnstileService;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationPredicate;
import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.context.propagation.ContextPropagators;
import io.opentelemetry.exporter.otlp.http.trace.OtlpHttpSpanExporter;
import io.opentelemetry.sdk.resources.Resource;
import io.opentelemetry.sdk.trace.export.SpanExporter;
import io.opentelemetry.sdk.trace.samplers.Sampler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.micrometer.observation.autoconfigure.ObservationAutoConfiguration;
import org.springframework.boot.micrometer.tracing.autoconfigure.MicrometerTracingAutoConfiguration;
import org.springframework.boot.micrometer.tracing.opentelemetry.autoconfigure.OpenTelemetryEventPublisherBeansApplicationListener;
import org.springframework.boot.micrometer.tracing.opentelemetry.autoconfigure.OpenTelemetryTracingAutoConfiguration;
import org.springframework.boot.micrometer.tracing.opentelemetry.autoconfigure.otlp.OtlpTracingAutoConfiguration;
import org.springframework.boot.micrometer.tracing.opentelemetry.autoconfigure.otlp.OtlpTracingConnectionDetails;
import org.springframework.boot.micrometer.tracing.opentelemetry.autoconfigure.otlp.Transport;
import org.springframework.boot.opentelemetry.autoconfigure.OpenTelemetrySdkAutoConfiguration;
import org.springframework.boot.restclient.autoconfigure.RestClientAutoConfiguration;
import org.springframework.boot.restclient.autoconfigure.RestClientObservationAutoConfiguration;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.http.MediaType;
import org.springframework.http.server.observation.ServerRequestObservationContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Traces with the application's own settings (application.properties and TracingConfig over
 * Spring Boot's auto-configuration): Spring Boot reads the standard OTEL_* variables, no exporter
 * at all without an OTLP endpoint, every trace sampled, W3C tracecontext only, the platform's log
 * context keys, traceparent on outgoing calls, and no traces of the health check.
 */
class TracingConfigTests {

	private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
			.withInitializer(new ConfigDataApplicationContextInitializer())
			.withConfiguration(AutoConfigurations.of(
					ObservationAutoConfiguration.class,
					MicrometerTracingAutoConfiguration.class,
					OpenTelemetrySdkAutoConfiguration.class,
					OpenTelemetryTracingAutoConfiguration.class,
					OtlpTracingAutoConfiguration.class,
					RestClientAutoConfiguration.class,
					RestClientObservationAutoConfiguration.class))
			// What spring.factories does in the application: span scopes reach the log context (MDC).
			.withInitializer(context -> context.addApplicationListener(new OpenTelemetryEventPublisherBeansApplicationListener()))
			.withUserConfiguration(TracingConfig.class, TraceHeaders.class);

	static {
		OpenTelemetryEventPublisherBeansApplicationListener.addWrapper();
	}

	@AfterEach
	void clearLogContext() {
		MDC.clear();
	}

	@Test
	void withoutAnEndpointThereIsNoExporter() {
		contextRunner.run(context -> {
			assertThat(context).hasNotFailed();
			assertThat(context).doesNotHaveBean(OtlpTracingConnectionDetails.class);
			assertThat(context).doesNotHaveBean(SpanExporter.class);
			assertThat(context).hasSingleBean(Tracer.class);
		});
	}

	@Test
	void theEndpointTurnsTheOtlpExporterOn() {
		// What Spring Boot makes of OTEL_EXPORTER_OTLP_ENDPOINT=http://otel-collector:4318 (below).
		contextRunner.withPropertyValues("management.opentelemetry.tracing.export.otlp.endpoint=http://otel-collector:4318/v1/traces")
				.run(context -> {
					assertThat(context).hasSingleBean(OtlpHttpSpanExporter.class);
					assertThat(context.getBean(OtlpTracingConnectionDetails.class).getUrl(Transport.HTTP))
							.isEqualTo("http://otel-collector:4318/v1/traces");
				});
	}

	@Test
	void springBootReadsTheStandardOtelVariables() throws Exception {
		// Environment variables cannot be set inside this JVM: a child JVM runs Spring Boot's mapping.
		assertThat(otelVariablesMappedBySpringBoot(Map.of())).isEqualTo("endpoint=null sampler=null");
		assertThat(otelVariablesMappedBySpringBoot(Map.of("OTEL_EXPORTER_OTLP_ENDPOINT", "http://otel-collector:4318",
				"OTEL_TRACES_SAMPLER", "parentbased_always_on")))
				.isEqualTo("endpoint=http://otel-collector:4318/v1/traces sampler=PARENT_BASED_ALWAYS_ON");
		assertThat(otelVariablesMappedBySpringBoot(Map.of("OTEL_EXPORTER_OTLP_ENDPOINT", "http://otel-collector:4318",
				"OTEL_EXPORTER_OTLP_TRACES_ENDPOINT", "http://collector.example:4318/custom/traces")))
				.startsWith("endpoint=http://collector.example:4318/custom/traces ");
		assertThat(otelVariablesMappedBySpringBoot(Map.of("OTEL_EXPORTER_OTLP_ENDPOINT", "")))
				.startsWith("endpoint=null ");
	}

	@Test
	void everyTraceIsSampledAndOnlyTraceContextIsPropagated() {
		contextRunner.run(context -> {
			assertThat(context.getBean(Sampler.class).getDescription())
					.isEqualTo(Sampler.parentBased(Sampler.alwaysOn()).getDescription());
			assertThat(context.getBean(ContextPropagators.class).getTextMapPropagator().fields())
					.containsExactlyInAnyOrder("traceparent", "tracestate");
		});
	}

	@Test
	void theServiceNameIsOtelServiceName() {
		contextRunner.withPropertyValues("OTEL_SERVICE_NAME=place-test").run(context -> {
			assertThat(context.getEnvironment().getProperty("spring.application.name")).isEqualTo("place-test");
			assertThat(context.getBean(Resource.class).getAttribute(AttributeKey.stringKey("service.name")))
					.isEqualTo("place-test");
		});
		contextRunner.run(context ->
				assertThat(context.getEnvironment().getProperty("spring.application.name")).isEqualTo("place"));
	}

	@Test
	void theLogContextGetsTheTraceAndSpanIds() {
		contextRunner.run(context -> {
			Tracer tracer = context.getBean(Tracer.class);
			Span span = tracer.nextSpan().name("job").start();
			try (Tracer.SpanInScope ignored = tracer.withSpan(span)) {
				assertThat(MDC.get("trace_id")).isEqualTo(span.context().traceId()).matches("[0-9a-f]{32}");
				assertThat(MDC.get("span_id")).isEqualTo(span.context().spanId()).matches("[0-9a-f]{16}");
				assertThat(MDC.get("traceId")).isNull();
			} finally {
				span.end();
			}
		});
	}

	@Test
	void outgoingCallsCarryTraceparentOnly() {
		contextRunner.run(context -> {
			RestClient.Builder builder = context.getBean(RestClient.Builder.class);
			MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
			TurnstileService turnstile = new TurnstileService("secret", builder);
			Tracer tracer = context.getBean(Tracer.class);
			Span span = tracer.nextSpan().name("request").start();
			MDC.put("request_id", "req-7");
			try (Tracer.SpanInScope ignored = tracer.withSpan(span)) {
				server.expect(requestTo("https://challenges.cloudflare.com/turnstile/v0/siteverify"))
						.andExpect(header("traceparent", matchesPattern("00-" + span.context().traceId() + "-[0-9a-f]{16}-0[13]")))
						// The request id goes only to our own services (Keycloak), not to Cloudflare.
						.andExpect(headerDoesNotExist("X-Request-Id"))
						.andExpect(headerDoesNotExist("baggage"))
						.andExpect(headerDoesNotExist("b3"))
						.andRespond(withSuccess("{\"success\":true}", MediaType.APPLICATION_JSON));
				assertThat(turnstile.verifyToken("token")).isTrue();
				server.verify();
			} finally {
				span.end();
			}
		});
	}

	@Test
	void theHealthCheckIsNotObserved() {
		contextRunner.run(context -> {
			ObservationPredicate predicate = context.getBean("healthCheckIsNotObserved", ObservationPredicate.class);
			assertThat(predicate.test("http.server.requests", serverContext("/health"))).isFalse();
			assertThat(predicate.test("http.server.requests", serverContext("/api/auth/mode"))).isTrue();
			assertThat(predicate.test("tasks.scheduled.execution", new Observation.Context())).isTrue();
		});
	}

	@Test
	void callsOutsideSpringClientsGetTheSameHeaders() {
		contextRunner.run(context -> {
			TraceHeaders traceHeaders = context.getBean(TraceHeaders.class);
			assertThat(traceHeaders.current()).isEmpty();

			Tracer tracer = context.getBean(Tracer.class);
			Span span = tracer.nextSpan().name("request").start();
			MDC.put("request_id", "req-8");
			try (Tracer.SpanInScope ignored = tracer.withSpan(span)) {
				assertThat(traceHeaders.current())
						.containsEntry("X-Request-Id", "req-8")
						.doesNotContainKey("baggage");
				// Sampled; 03 also marks the trace id random (W3C Trace Context Level 2).
				assertThat(traceHeaders.current().get("traceparent"))
						.matches("00-" + span.context().traceId() + "-" + span.context().spanId() + "-0[13]");
			} finally {
				span.end();
			}
		});
	}

	private static ServerRequestObservationContext serverContext(String path) {
		return new ServerRequestObservationContext(new MockHttpServletRequest("GET", path), new MockHttpServletResponse());
	}

	/** OtelVariablesProbe's output in a child JVM with exactly these OTEL_* variables. */
	private static String otelVariablesMappedBySpringBoot(Map<String, String> variables)
			throws IOException, InterruptedException {
		String java = System.getProperty("java.home") + File.separator + "bin" + File.separator + "java";
		ProcessBuilder process = new ProcessBuilder(List.of(java, "-cp", System.getProperty("java.class.path"),
				OtelVariablesProbe.class.getName()));
		process.environment().keySet().removeIf(name -> name.startsWith("OTEL_"));
		process.environment().putAll(variables);
		Path log = Files.createTempFile("otel-variables", ".txt");
		try {
			process.redirectErrorStream(true).redirectOutput(log.toFile());
			Process child = process.start();
			if (!child.waitFor(60, TimeUnit.SECONDS)) {
				child.destroyForcibly();
				throw new AssertionError("the OTEL variables probe did not finish in 60 s");
			}
			String output = Files.readString(log, StandardCharsets.UTF_8);
			assertThat(child.exitValue()).as(output).isZero();
			return output.lines().filter(line -> line.startsWith("endpoint=")).findFirst().orElse(output);
		} finally {
			Files.deleteIfExists(log);
		}
	}
}
