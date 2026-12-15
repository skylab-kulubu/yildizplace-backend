package com.weblab.rplace.weblab.rplace;

import io.opentelemetry.sdk.common.CompletableResultCode;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SpanExporter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The whole application over HTTP with tracing on, as in production (README, "Loglar ve izler"):
 * an incoming traceparent continues in the access line's trace_id, X-Request-Id comes back, a
 * request makes one span and the health check none, and the request latency histogram (the
 * platform's buckets) is on the management port.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMetrics
@AutoConfigureTracing
@Import({PostgresTestcontainer.class, ObservabilityTests.RecordedSpans.class})
@ActiveProfiles("test")
@TestPropertySource(properties = "management.server.port=0")
@ExtendWith(OutputCaptureExtension.class)
class ObservabilityTests {

	private static final String TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";

	private final HttpClient http = HttpClient.newHttpClient();

	private final ObjectMapper json = new ObjectMapper();

	@Autowired
	private RecordingSpanExporter spans;

	@Autowired
	private SdkTracerProvider tracerProvider;

	@LocalServerPort
	private int apiPort;

	@LocalManagementPort
	private int managementPort;

	@Test
	void theAccessLineContinuesTheIncomingTrace(CapturedOutput output) throws Exception {
		HttpResponse<String> response = http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + apiPort + "/api/auth/mode?x=secret"))
				.header("traceparent", "00-" + TRACE_ID + "-00f067aa0ba902b7-01")
				.header("X-Request-Id", "probe-1")
				.GET().build(), HttpResponse.BodyHandlers.ofString());

		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(response.headers().firstValue("X-Request-Id")).hasValue("probe-1");
		JsonNode access = accessLine(output, "probe-1").orElseThrow();
		assertThat(access.get("level").asString()).isEqualTo("info");
		assertThat(access.get("service").asString()).isEqualTo("place");
		assertThat(access.get("method").asString()).isEqualTo("GET");
		assertThat(access.get("route").asString()).isEqualTo("/api/auth/mode");
		assertThat(access.get("status").asInt()).isEqualTo(200);
		assertThat(access.get("trace_id").asString()).isEqualTo(TRACE_ID);
		assertThat(access.get("span_id").asString()).matches("[0-9a-f]{16}").isNotEqualTo("00f067aa0ba902b7");
		assertThat(access.toString()).doesNotContain("secret").doesNotContain("127.0.0.1");
	}

	@Test
	void theHealthCheckMakesNoSpansAndARequestMakesOne() throws Exception {
		String traceId = "0af7651916cd43dd8448eb211c80319c";
		tracerProvider.forceFlush().join(5, TimeUnit.SECONDS);
		spans.recorded.clear();

		get(apiPort, "/health", "health-span-probe");
		http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + apiPort + "/api/auth/mode"))
				.header("traceparent", "00-" + traceId + "-b7ad6b7169203331-01")
				.GET().build(), HttpResponse.BodyHandlers.ofString());

		// The request's span ends as the request ends; the health check's would have ended before it.
		for (int attempt = 0; attempt < 50 && spans.recorded.stream().noneMatch(s -> s.getTraceId().equals(traceId)); attempt++) {
			tracerProvider.forceFlush().join(5, TimeUnit.SECONDS);
			Thread.sleep(100);
		}
		assertThat(spans.recorded).as("spans: %s", spans.recorded).hasSize(1);
		assertThat(spans.recorded.get(0).getTraceId()).isEqualTo(traceId);
	}

	@Test
	void anUnsafeRequestIdIsReplaced(CapturedOutput output) throws Exception {
		HttpResponse<String> response = get(apiPort, "/api/auth/mode", "bad id");

		String id = response.headers().firstValue("X-Request-Id").orElseThrow();
		assertThat(id).isNotEqualTo("bad id").matches("[0-9a-f-]{36}");
		JsonNode access = accessLine(output, id).orElseThrow();
		assertThat(access.get("trace_id").asString()).matches("[0-9a-f]{32}");
	}

	@Test
	void theHealthCheckWritesNoAccessLine(CapturedOutput output) throws Exception {
		HttpResponse<String> response = get(apiPort, "/health", "health-probe");

		assertThat(response.headers().firstValue("X-Request-Id")).hasValue("health-probe");
		assertThat(accessLine(output, "health-probe")).isEmpty();
	}

	@Test
	void theLatencyHistogramIsOnTheManagementPort() throws Exception {
		get(apiPort, "/api/auth/mode", "histogram-probe");

		get(apiPort, "/health", "health-metrics-probe");

		String metrics = get(managementPort, "/actuator/prometheus", "metrics").body();
		// The platform's buckets, 5 ms to 10 s; the health check is not counted.
		assertThat(metrics)
				.containsPattern("http_server_requests_seconds_bucket\\{[^}]*uri=\"/api/auth/mode\"[^}]*le=\"0.005\"")
				.containsPattern("http_server_requests_seconds_bucket\\{[^}]*uri=\"/api/auth/mode\"[^}]*le=\"10.0\"")
				.doesNotContainPattern("http_server_requests_seconds_count\\{[^}]*uri=\"/health\"");
	}

	/** Every span the application ends, next to Spring Boot's own exporters. */
	@TestConfiguration(proxyBeanMethods = false)
	static class RecordedSpans {

		@Bean
		RecordingSpanExporter recordingSpanExporter() {
			return new RecordingSpanExporter();
		}
	}

	static class RecordingSpanExporter implements SpanExporter {

		final List<SpanData> recorded = new CopyOnWriteArrayList<>();

		@Override
		public CompletableResultCode export(Collection<SpanData> spans) {
			recorded.addAll(spans);
			return CompletableResultCode.ofSuccess();
		}

		@Override
		public CompletableResultCode flush() {
			return CompletableResultCode.ofSuccess();
		}

		@Override
		public CompletableResultCode shutdown() {
			return CompletableResultCode.ofSuccess();
		}
	}

	private HttpResponse<String> get(int port, String path, String requestId) throws Exception {
		return http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
				.header("X-Request-Id", requestId).GET().build(), HttpResponse.BodyHandlers.ofString());
	}

	// The access line of one request, written as the request ends (just after the response may
	// have reached the client). Lines that are not JSON (other tools in the test run) are skipped.
	private Optional<JsonNode> accessLine(CapturedOutput output, String requestId) throws Exception {
		for (int attempt = 0; attempt < 20; attempt++) {
			for (String line : output.getOut().lines().filter(l -> l.startsWith("{")).toList()) {
				JsonNode node = json.readTree(line);
				if (requestId.equals(node.path("request_id").asString()) && node.has("route")) {
					return Optional.of(node);
				}
			}
			Thread.sleep(100);
		}
		return Optional.empty();
	}
}
