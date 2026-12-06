package com.weblab.rplace.weblab.rplace.core.observability;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.logging.LoggingInitializationContext;
import org.springframework.boot.logging.LoggingSystem;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.env.MockEnvironment;

import java.util.ArrayList;
import java.util.List;

import static net.logstash.logback.argument.StructuredArguments.kv;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The log lines (logback-spring.xml; README, "Loglar ve izler"): one JSON object per line on
 * stdout with the platform's field names, trace_id/span_id from Micrometer Tracing's MDC keys,
 * and no other MDC value.
 */
@ExtendWith(OutputCaptureExtension.class)
class JsonLogTests {

	private static final String TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";

	private static final String SPAN_ID = "00f067aa0ba902b7";

	private final ObjectMapper json = new ObjectMapper();

	private final LoggingSystem loggingSystem = LoggingSystem.get(getClass().getClassLoader());

	@BeforeEach
	void initializeLikeTheApplication() {
		// The application's own logging setup, as Spring Boot runs it at startup (no dev profile).
		MockEnvironment environment = new MockEnvironment().withProperty("spring.application.name", "place");
		loggingSystem.cleanUp();
		loggingSystem.beforeInitialize();
		loggingSystem.initialize(new LoggingInitializationContext(environment), "classpath:logback-spring.xml", null);
	}

	@AfterEach
	void reset() {
		MDC.clear();
		// The next Spring context sets logging up again for itself.
		loggingSystem.cleanUp();
	}

	@Test
	void aLineInARequestHasEveryField(CapturedOutput output) throws Exception {
		MDC.put("request_id", "req-1");
		MDC.put("traceId", TRACE_ID);
		MDC.put("spanId", SPAN_ID);
		MDC.put("somethingElse", "not logged");
		LoggerFactory.getLogger("place.test").warn("pixel refused for {}", "reason");

		JsonNode line = lastLine(output);
		assertThat(line.get("time").asText()).matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{3}Z");
		assertThat(line.get("level").asText()).isEqualTo("warn");
		assertThat(line.get("msg").asText()).isEqualTo("pixel refused for reason");
		assertThat(line.get("service").asText()).isEqualTo("place");
		assertThat(line.get("request_id").asText()).isEqualTo("req-1");
		assertThat(line.get("trace_id").asText()).isEqualTo(TRACE_ID);
		assertThat(line.get("span_id").asText()).isEqualTo(SPAN_ID);
		assertThat(fieldNames(line)).doesNotContain("traceId", "spanId", "somethingElse", "@timestamp", "message",
				"level_value", "@version", "thread_name");
	}

	@Test
	void aLineOutsideARequestHasNoCorrelationFields(CapturedOutput output) throws Exception {
		LoggerFactory.getLogger("place.test").info("started");

		JsonNode line = lastLine(output);
		assertThat(line.get("level").asText()).isEqualTo("info");
		assertThat(fieldNames(line)).contains("time", "level", "msg", "service")
				.doesNotContain("request_id", "trace_id", "span_id");
	}

	@Test
	void keyValueArgumentsAreFieldsAndPlainArgumentsAreNot(CapturedOutput output) throws Exception {
		Logger log = LoggerFactory.getLogger("place.test");
		log.info("{} {}", kv("route", "/api/x/{id}"), kv("status", 200));
		JsonNode access = lastLine(output);
		assertThat(access.get("route").asText()).isEqualTo("/api/x/{id}");
		assertThat(access.get("status").asInt()).isEqualTo(200);

		log.info("plain {}", "argument");
		assertThat(fieldNames(lastLine(output))).doesNotContain("argument");
	}

	@Test
	void anErrorHasItsStackTrace(CapturedOutput output) throws Exception {
		LoggerFactory.getLogger("place.test").error("failed", new IllegalStateException("cause"));

		JsonNode line = lastLine(output);
		assertThat(line.get("level").asText()).isEqualTo("error");
		assertThat(line.get("stack_trace").asText()).contains("IllegalStateException");
	}

	@Test
	void everyLineIsOneJsonObject(CapturedOutput output) throws Exception {
		Logger log = LoggerFactory.getLogger("place.test");
		log.info("first\nsecond");
		log.debug("not at info");

		List<String> lines = output.getOut().lines().filter(l -> !l.isBlank()).toList();
		assertThat(lines).isNotEmpty();
		for (String l : lines) {
			assertThat(json.readTree(l).isObject()).as(l).isTrue();
		}
	}

	private JsonNode lastLine(CapturedOutput output) throws Exception {
		List<String> lines = output.getOut().lines().filter(l -> !l.isBlank()).toList();
		return json.readTree(lines.get(lines.size() - 1));
	}

	private static List<String> fieldNames(JsonNode line) {
		List<String> names = new ArrayList<>();
		line.fieldNames().forEachRemaining(names::add);
		return names;
	}
}
