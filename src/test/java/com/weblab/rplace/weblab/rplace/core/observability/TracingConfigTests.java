package com.weblab.rplace.weblab.rplace.core.observability;

import com.weblab.rplace.weblab.rplace.core.utilities.turnstile.TurnstileService;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationPredicate;
import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.context.propagation.ContextPropagators;
import io.opentelemetry.exporter.otlp.http.trace.OtlpHttpSpanExporter;
import io.opentelemetry.sdk.trace.export.SpanExporter;
import io.opentelemetry.sdk.trace.samplers.Sampler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration;
import org.springframework.boot.actuate.autoconfigure.observation.web.client.HttpClientObservationsAutoConfiguration;
import org.springframework.boot.actuate.autoconfigure.tracing.MicrometerTracingAutoConfiguration;
import org.springframework.boot.actuate.autoconfigure.tracing.otlp.OtlpAutoConfiguration;
import org.springframework.boot.actuate.autoconfigure.tracing.otlp.OtlpTracingConnectionDetails;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.web.client.RestTemplateAutoConfiguration;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.web.client.MockServerRestTemplateCustomizer;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.MediaType;
import org.springframework.http.server.observation.ServerRequestObservationContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Traces with the application's own settings (application.properties and TracingConfig over
 * Spring Boot's auto-configuration): no exporter at all without an OTLP endpoint, every trace
 * sampled, W3C tracecontext only, traceparent on outgoing calls, and no traces of the health check.
 */
class TracingConfigTests {

	private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
			.withInitializer(new ConfigDataApplicationContextInitializer())
			.withConfiguration(AutoConfigurations.of(
					ObservationAutoConfiguration.class,
					MicrometerTracingAutoConfiguration.class,
					org.springframework.boot.actuate.autoconfigure.opentelemetry.OpenTelemetryAutoConfiguration.class,
					org.springframework.boot.actuate.autoconfigure.tracing.OpenTelemetryAutoConfiguration.class,
					OtlpAutoConfiguration.class,
					RestTemplateAutoConfiguration.class,
					HttpClientObservationsAutoConfiguration.class))
			.withUserConfiguration(TracingConfig.class, TraceHeaders.class);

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
	void aBlankEndpointIsNoEndpoint() {
		contextRunner.withPropertyValues("OTEL_EXPORTER_OTLP_ENDPOINT= ", "OTEL_EXPORTER_OTLP_TRACES_ENDPOINT=")
				.run(context -> assertThat(context).doesNotHaveBean(SpanExporter.class));
	}

	@Test
	void theEndpointTurnsTheOtlpExporterOn() {
		contextRunner.withPropertyValues("OTEL_EXPORTER_OTLP_ENDPOINT=http://otel-collector:4318").run(context -> {
			assertThat(context).hasSingleBean(OtlpHttpSpanExporter.class);
			assertThat(context.getBean(OtlpTracingConnectionDetails.class).getUrl())
					.isEqualTo("http://otel-collector:4318/v1/traces");
		});
	}

	@Test
	void theTracesEndpointIsUsedAsIs() {
		contextRunner.withPropertyValues("OTEL_EXPORTER_OTLP_ENDPOINT=http://otel-collector:4318",
						"OTEL_EXPORTER_OTLP_TRACES_ENDPOINT=http://collector.example:4318/custom/traces")
				.run(context -> assertThat(context.getBean(OtlpTracingConnectionDetails.class).getUrl())
						.isEqualTo("http://collector.example:4318/custom/traces"));
		assertThat(TracingConfig.tracesUrl(null, "http://otel-collector:4318/")).isEqualTo("http://otel-collector:4318/v1/traces");
	}

	@Test
	void everyTraceIsSampledAndOnlyTraceContextIsPropagated() {
		contextRunner.run(context -> {
			assertThat(context.getBean(Sampler.class).getDescription())
					.isEqualTo("ParentBased{root:TraceIdRatioBased{1.000000},remoteParentSampled:AlwaysOnSampler,"
							+ "remoteParentNotSampled:AlwaysOffSampler,localParentSampled:AlwaysOnSampler,"
							+ "localParentNotSampled:AlwaysOffSampler}");
			assertThat(context.getBean(ContextPropagators.class).getTextMapPropagator().fields())
					.containsExactlyInAnyOrder("traceparent", "tracestate");
		});
	}

	@Test
	void theServiceNameAndResourceAttributesComeFromTheOtelVariables() {
		contextRunner.withPropertyValues("OTEL_SERVICE_NAME=place-test",
						"OTEL_RESOURCE_ATTRIBUTES=deployment.environment.name=production,service.name=ignored,broken")
				.run(context -> {
					assertThat(context.getEnvironment().getProperty("spring.application.name")).isEqualTo("place-test");
					var attributes = TracingConfig.resourceAttributes(
							context.getEnvironment().getProperty("OTEL_RESOURCE_ATTRIBUTES"));
					assertThat(attributes.get(AttributeKey.stringKey("deployment.environment.name"))).isEqualTo("production");
					assertThat(attributes.get(AttributeKey.stringKey("service.name"))).isNull();
					assertThat(attributes.size()).isEqualTo(1);
				});
		contextRunner.run(context ->
				assertThat(context.getEnvironment().getProperty("spring.application.name")).isEqualTo("place"));
		assertThat(TracingConfig.resourceAttributes("team=sky%20lab,a=b+c").get(AttributeKey.stringKey("team")))
				.isEqualTo("sky lab");
		assertThat(TracingConfig.resourceAttributes("a=b+c").get(AttributeKey.stringKey("a"))).isEqualTo("b+c");
	}

	@Test
	void theLogContextGetsTheTraceAndSpanIds() {
		contextRunner.run(context -> {
			Tracer tracer = context.getBean(Tracer.class);
			Span span = tracer.nextSpan().name("job").start();
			try (Tracer.SpanInScope ignored = tracer.withSpan(span)) {
				assertThat(MDC.get("traceId")).isEqualTo(span.context().traceId()).matches("[0-9a-f]{32}");
				assertThat(MDC.get("spanId")).isEqualTo(span.context().spanId()).matches("[0-9a-f]{16}");
			} finally {
				span.end();
			}
		});
	}

	@Test
	void restTemplateCallsCarryTraceparentOnly() {
		contextRunner.run(context -> {
			MockServerRestTemplateCustomizer mockServer = new MockServerRestTemplateCustomizer();
			RestTemplateBuilder builder = context.getBean(RestTemplateBuilder.class).additionalCustomizers(mockServer);
			TurnstileService turnstile = new TurnstileService("secret", builder);
			Tracer tracer = context.getBean(Tracer.class);
			Span span = tracer.nextSpan().name("request").start();
			MDC.put("request_id", "req-7");
			try (Tracer.SpanInScope ignored = tracer.withSpan(span)) {
				mockServer.getServer()
						.expect(requestTo("https://challenges.cloudflare.com/turnstile/v0/siteverify"))
						.andExpect(header("traceparent", matchesPattern("00-" + span.context().traceId() + "-[0-9a-f]{16}-01")))
						// The request id goes only to our own services (Keycloak), not to Cloudflare.
						.andExpect(headerDoesNotExist("X-Request-Id"))
						.andExpect(headerDoesNotExist("baggage"))
						.andExpect(headerDoesNotExist("b3"))
						.andRespond(withSuccess("{\"success\":true}", MediaType.APPLICATION_JSON));
				assertThat(turnstile.verifyToken("token")).isTrue();
				mockServer.getServer().verify();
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

	private static ServerRequestObservationContext serverContext(String path) {
		return new ServerRequestObservationContext(new MockHttpServletRequest("GET", path), new MockHttpServletResponse());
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
						.containsEntry("traceparent", "00-" + span.context().traceId() + "-" + span.context().spanId() + "-01")
						.doesNotContainKey("baggage");
			} finally {
				span.end();
			}
		});
	}
}
