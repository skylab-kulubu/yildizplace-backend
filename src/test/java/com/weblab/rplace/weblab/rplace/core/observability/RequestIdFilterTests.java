package com.weblab.rplace.weblab.rplace.core.observability;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.mock.web.MockAsyncContext;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.HandlerMapping;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * X-Request-Id (README, "Loglar ve izler"): a safe incoming id is kept, anything else is
 * replaced; the id is on the response and in the log context while the request runs, and
 * each request ends with one access line without the raw path or the query.
 */
class RequestIdFilterTests {

	private static final String UUID_SHAPE = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";

	private final RequestIdFilter filter = new RequestIdFilter();

	private final Logger logger = (Logger) LoggerFactory.getLogger(RequestIdFilter.class);

	private final ListAppender<ILoggingEvent> lines = new ListAppender<>();

	@BeforeEach
	void listen() {
		lines.start();
		logger.addAppender(lines);
	}

	@AfterEach
	void stopListening() {
		logger.detachAppender(lines);
		MDC.clear();
	}

	@Test
	void aSafeIncomingIdIsKeptAndWrittenBack() throws Exception {
		MockHttpServletRequest request = request("/api/pixels/getColors");
		request.addHeader("X-Request-Id", "edge-01.Abc_9");
		AtomicReference<String> duringRequest = new AtomicReference<>();
		MockHttpServletResponse response = run(request, duringRequest, 200);

		assertThat(response.getHeader("X-Request-Id")).isEqualTo("edge-01.Abc_9");
		assertThat(duringRequest.get()).isEqualTo("edge-01.Abc_9");
	}

	@ParameterizedTest
	@ValueSource(strings = {"", " ", "abc def", "abc\ninjected", "a\"b", "çok", "a/b", "{x}"})
	void anUnsafeIncomingIdIsReplaced(String incoming) throws Exception {
		MockHttpServletRequest request = request("/api/pixels/getColors");
		request.addHeader("X-Request-Id", incoming);
		AtomicReference<String> duringRequest = new AtomicReference<>();
		MockHttpServletResponse response = run(request, duringRequest, 200);

		assertThat(response.getHeader("X-Request-Id")).matches(UUID_SHAPE).isEqualTo(duringRequest.get());
	}

	@Test
	void theLengthLimitIs128() {
		assertThat(RequestIdFilter.accepted("a".repeat(128))).isEqualTo("a".repeat(128));
		assertThat(RequestIdFilter.accepted("a".repeat(129))).matches(UUID_SHAPE);
	}

	@Test
	void aRequestWithoutAnIdGetsANewOne() throws Exception {
		AtomicReference<String> duringRequest = new AtomicReference<>();
		MockHttpServletResponse response = run(request("/api/pixels/getColors"), duringRequest, 200);

		assertThat(response.getHeader("X-Request-Id")).matches(UUID_SHAPE).isEqualTo(duringRequest.get());
		assertThat(RequestIdFilter.accepted(null)).isNotEqualTo(RequestIdFilter.accepted(null));
	}

	@Test
	void theIdLeavesTheLogContextAfterTheRequest() throws Exception {
		run(request("/api/pixels/getColors"), new AtomicReference<>(), 200);

		assertThat(MDC.get("request_id")).isNull();
	}

	@Test
	void theAccessLineHasTheRouteNotThePathOrTheQuery() throws Exception {
		MockHttpServletRequest request = request("/api/pixelLogs/getByMail/someone@std.yildiz.edu.tr");
		request.setQueryString("token=secret");
		request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/api/pixelLogs/getByMail/{mail}");
		run(request, new AtomicReference<>(), 200);

		assertThat(lines.list).hasSize(1);
		ILoggingEvent line = lines.list.get(0);
		assertThat(line.getLevel()).isEqualTo(Level.INFO);
		assertThat(line.getFormattedMessage())
				.startsWith("method=GET route=/api/pixelLogs/getByMail/{mail} status=200 duration_ms=")
				.doesNotContain("someone").doesNotContain("secret");
		assertThat(line.getMDCPropertyMap()).containsKey("request_id");
		assertThat(fieldNames(line)).containsExactly("method", "route", "status", "duration_ms");
		assertThat(line.getKeyValuePairs().get(2).value).isEqualTo(200);
	}

	@Test
	void anUnmatchedRequestIsUnmatched() throws Exception {
		run(request("/nothing/here"), new AtomicReference<>(), 404);

		assertThat(lines.list.get(0).getFormattedMessage()).contains("route=unmatched status=404");
	}

	@Test
	void theStaticResourcePatternIsUnmatched() throws Exception {
		MockHttpServletRequest request = request("/no/such/page");
		request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/**");
		run(request, new AtomicReference<>(), 404);

		assertThat(lines.list.get(0).getFormattedMessage()).contains("route=unmatched status=404");
	}

	@Test
	void anAsyncRequestWritesItsLineWhenItCompletes() throws Exception {
		MockHttpServletRequest request = request("/rplace/1/abc/xhr_streaming");
		request.setAsyncSupported(true);
		request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/rplace/**");
		request.addHeader("X-Request-Id", "async-1");
		MockHttpServletResponse response = new MockHttpServletResponse();
		filter.doFilter(request, response, new MockFilterChain(new HttpServlet() {
			@Override
			protected void service(HttpServletRequest req, HttpServletResponse resp) {
				req.startAsync();
			}
		}));
		assertThat(lines.list).isEmpty();
		assertThat(MDC.get("request_id")).isNull();

		response.setStatus(500);
		((MockAsyncContext) request.getAsyncContext()).complete();

		assertThat(lines.list).hasSize(1);
		assertThat(lines.list.get(0).getLevel()).isEqualTo(Level.ERROR);
		assertThat(lines.list.get(0).getFormattedMessage()).contains("route=/rplace/** status=500");
		assertThat(lines.list.get(0).getMDCPropertyMap()).containsEntry("request_id", "async-1");
		assertThat(MDC.get("request_id")).isNull();
	}

	@Test
	void a5xxIsAnErrorLine() throws Exception {
		run(request("/api/pixels/getColors"), new AtomicReference<>(), 503);

		assertThat(lines.list.get(0).getLevel()).isEqualTo(Level.ERROR);
	}

	@Test
	void anExceptionIsA500Line() {
		MockFilterChain failing = new MockFilterChain(new HttpServlet() {
			@Override
			protected void service(HttpServletRequest req, HttpServletResponse resp) {
				throw new IllegalStateException("boom");
			}
		});

		assertThatThrownBy(() -> filter.doFilter(request("/api/pixels/getColors"), new MockHttpServletResponse(), failing))
				.isInstanceOf(IllegalStateException.class);
		assertThat(lines.list.get(0).getLevel()).isEqualTo(Level.ERROR);
		assertThat(lines.list.get(0).getFormattedMessage()).contains("status=500");
		assertThat(MDC.get("request_id")).isNull();
	}

	@Test
	void theHealthCheckAndTheActuatorWriteNoAccessLine() throws Exception {
		run(request("/health"), new AtomicReference<>(), 200);
		run(request("/actuator/prometheus"), new AtomicReference<>(), 200);

		assertThat(lines.list).isEmpty();
	}

	private static MockHttpServletRequest request(String path) {
		MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
		request.setRemoteAddr("198.51.100.7");
		return request;
	}

	private MockHttpServletResponse run(MockHttpServletRequest request, AtomicReference<String> duringRequest, int status)
			throws Exception {
		MockHttpServletResponse response = new MockHttpServletResponse();
		filter.doFilter(request, response, new MockFilterChain(new HttpServlet() {
			@Override
			protected void service(HttpServletRequest req, HttpServletResponse resp) {
				duringRequest.set(MDC.get("request_id"));
				resp.setStatus(status);
			}
		}));
		return response;
	}

	// The line's key-value pairs: its JSON fields (PlaceLogFormat).
	private static List<String> fieldNames(ILoggingEvent line) {
		return line.getKeyValuePairs().stream().map(pair -> pair.key).toList();
	}
}
