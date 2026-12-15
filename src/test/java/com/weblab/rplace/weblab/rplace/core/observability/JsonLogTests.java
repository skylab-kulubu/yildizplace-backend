package com.weblab.rplace.weblab.rplace.core.observability;

import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.util.ContextInitializer;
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
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;
import org.springframework.core.env.PropertiesPropertySource;
import org.springframework.mock.env.MockEnvironment;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The log lines (application.properties, PlaceLogFormat; README, "Loglar ve izler"): one JSON
 * object per line on stdout with the platform's field names, request_id, trace_id and span_id
 * from the log context and no other context value; plain lines in the dev profile.
 */
@ExtendWith(OutputCaptureExtension.class)
class JsonLogTests {

	private static final String TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";

	private static final String SPAN_ID = "00f067aa0ba902b7";

	private final ObjectMapper json = new ObjectMapper();

	private final LoggingSystem loggingSystem = LoggingSystem.get(getClass().getClassLoader());

	@BeforeEach
	void initializeLikeTheApplication() throws Exception {
		initialize(applicationProperties("application.properties"));
	}

	@AfterEach
	void reset() throws Exception {
		MDC.clear();
		loggingSystem.cleanUp();
		// Back to logback's own default setup, so tests that run later without a Spring context
		// (which sets logging up again for itself) do not depend on this class having run.
		LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
		context.reset();
		new ContextInitializer(context).autoConfig();
	}

	@Test
	void aLineInARequestHasEveryField(CapturedOutput output) {
		MDC.put("request_id", "req-1");
		MDC.put("trace_id", TRACE_ID);
		MDC.put("span_id", SPAN_ID);
		MDC.put("somethingElse", "not logged");
		LoggerFactory.getLogger("place.test").warn("pixel refused for {}", "reason");

		JsonNode line = lastLine(output);
		assertThat(line.get("time").asString()).matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{3}Z");
		assertThat(line.get("level").asString()).isEqualTo("warn");
		assertThat(line.get("msg").asString()).isEqualTo("pixel refused for reason");
		assertThat(line.get("service").asString()).isEqualTo("place");
		assertThat(line.get("logger").asString()).isEqualTo("place.test");
		assertThat(line.get("request_id").asString()).isEqualTo("req-1");
		assertThat(line.get("trace_id").asString()).isEqualTo(TRACE_ID);
		assertThat(line.get("span_id").asString()).isEqualTo(SPAN_ID);
		assertThat(fieldNames(line)).containsExactly("time", "level", "msg", "service", "logger", "request_id",
				"trace_id", "span_id");
	}

	@Test
	void aLineOutsideARequestHasNoCorrelationFields(CapturedOutput output) {
		LoggerFactory.getLogger("place.test").info("started");

		JsonNode line = lastLine(output);
		assertThat(line.get("level").asString()).isEqualTo("info");
		assertThat(fieldNames(line)).containsExactly("time", "level", "msg", "service", "logger");
	}

	@Test
	void keyValuePairsAreFieldsAndPlainArgumentsAreNot(CapturedOutput output) {
		Logger log = LoggerFactory.getLogger("place.test");
		log.atInfo().addKeyValue("route", "/api/x/{id}").addKeyValue("status", 200).addKeyValue("duration_ms", 3L)
				.log("access");
		JsonNode access = lastLine(output);
		assertThat(access.get("route").asString()).isEqualTo("/api/x/{id}");
		assertThat(access.get("status").isNumber()).isTrue();
		assertThat(access.get("status").asInt()).isEqualTo(200);
		assertThat(access.get("duration_ms").asLong()).isEqualTo(3L);

		log.info("plain {}", "argument");
		assertThat(fieldNames(lastLine(output))).doesNotContain("argument");
	}

	@Test
	void anErrorHasItsStackTrace(CapturedOutput output) {
		LoggerFactory.getLogger("place.test").error("failed", new IllegalStateException("outer",
				new IllegalArgumentException("root cause")));

		JsonNode line = lastLine(output);
		assertThat(line.get("level").asString()).isEqualTo("error");
		assertThat(line.get("msg").asString()).isEqualTo("failed");
		String stackTrace = line.get("stack_trace").asString();
		// Root cause first (logging.structured.json.stacktrace.root).
		assertThat(stackTrace.indexOf("root cause")).isLessThan(stackTrace.indexOf("outer"));
	}

	@Test
	void everyLineIsOneJsonObject(CapturedOutput output) {
		Logger log = LoggerFactory.getLogger("place.test");
		log.info("first\nsecond");
		log.debug("not at info");

		List<String> lines = output.getOut().lines().filter(l -> !l.isBlank()).toList();
		assertThat(lines).isNotEmpty();
		for (String l : lines) {
			assertThat(json.readTree(l).isObject()).as(l).isTrue();
		}
	}

	@Test
	void theDevProfileKeepsPlainLines(CapturedOutput output) throws Exception {
		loggingSystem.cleanUp();
		Properties dev = applicationProperties("application.properties");
		dev.putAll(applicationProperties("application-dev.properties"));
		initialize(dev);

		LoggerFactory.getLogger("place.test").info("plain line");

		String last = output.getOut().lines().filter(l -> !l.isBlank()).reduce((a, b) -> b).orElseThrow();
		assertThat(last).contains("plain line").doesNotStartWith("{");
	}

	private void initialize(Properties properties) {
		// The application's own logging setup, as Spring Boot runs it at startup.
		MockEnvironment environment = new MockEnvironment();
		environment.getPropertySources().addFirst(new PropertiesPropertySource("application", properties));
		loggingSystem.cleanUp();
		loggingSystem.beforeInitialize();
		loggingSystem.initialize(new LoggingInitializationContext(environment), null, null);
	}

	private static Properties applicationProperties(String name) throws Exception {
		return PropertiesLoaderUtils.loadProperties(new ClassPathResource(name));
	}

	private JsonNode lastLine(CapturedOutput output) {
		List<String> lines = output.getOut().lines().filter(l -> !l.isBlank()).toList();
		return json.readTree(lines.get(lines.size() - 1));
	}

	private static List<String> fieldNames(JsonNode line) {
		return new ArrayList<>(line.propertyNames());
	}
}
