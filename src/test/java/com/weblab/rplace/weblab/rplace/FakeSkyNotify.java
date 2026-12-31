package com.weblab.rplace.weblab.rplace;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.springframework.test.context.DynamicPropertyRegistry;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static java.nio.charset.StandardCharsets.UTF_8;

/**
 * A stand-in for SkyNotify's single-mail endpoint and for the two Keycloak endpoints a service
 * account needs (discovery and the token endpoint), in the test's JVM. It records every mail
 * request and answers it as the test said (answerNext), else 201 as SkyNotify does.
 */
final class FakeSkyNotify implements AutoCloseable {

	static final String CLIENT_SECRET = "test-service-secret";

	/** The connection ends without an answer: the caller cannot know whether the mail was taken. */
	static final int NO_ANSWER = 0;

	/** The connection stays open and nothing comes back. */
	static final int SILENCE = -1;

	/** A mail request that reached SkyNotify. */
	record MailRequest(String authorization, String idempotencyKey, String requestId, String body) {
	}

	private final List<MailRequest> mails = new CopyOnWriteArrayList<>();
	private final List<String> tokenRequests = new CopyOnWriteArrayList<>();
	private final Queue<Integer> nextAnswers = new ConcurrentLinkedQueue<>();
	private final AtomicInteger tokens = new AtomicInteger();
	private final HttpServer server;

	private volatile boolean keycloakRefuses;

	FakeSkyNotify() {
		try {
			server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
		server.createContext("/realms/e-skylab/.well-known/openid-configuration", this::discovery);
		server.createContext("/realms/e-skylab/token", this::token);
		server.createContext("/api/skynotify/v1/mail_tasks/single", this::mail);
		server.start();
	}

	/** Points the backend's mail at this SkyNotify and its Keycloak at this one. */
	void configureBackend(DynamicPropertyRegistry registry) {
		registry.add("place.mail.sender", () -> "skynotify");
		registry.add("skynotify.url", () -> base() + "/api/skynotify/");
		registry.add("keycloak.service-client-secret", () -> CLIENT_SECRET);
		registry.add("keycloak.issuer", this::issuer);
	}

	/** The status codes of the next answers (or NO_ANSWER, SILENCE), in order. A 201 asked for here does not say erase_after_send. */
	void answerNext(Integer... statuses) {
		nextAnswers.addAll(List.of(statuses));
	}

	void refuseTokens(boolean refuse) {
		keycloakRefuses = refuse;
	}

	List<MailRequest> mails() {
		return List.copyOf(mails);
	}

	/** The Authorization header and the form of every token request. */
	List<String> tokenRequests() {
		return List.copyOf(tokenRequests);
	}

	void reset() {
		mails.clear();
		tokenRequests.clear();
		nextAnswers.clear();
		keycloakRefuses = false;
	}

	@Override
	public void close() {
		server.stop(0);
	}

	private String base() {
		return "http://127.0.0.1:" + server.getAddress().getPort();
	}

	private String issuer() {
		return base() + "/realms/e-skylab";
	}

	private void discovery(HttpExchange exchange) throws IOException {
		answer(exchange, 200, """
				{"issuer":"%1$s","authorization_endpoint":"%1$s/auth","token_endpoint":"%1$s/token","jwks_uri":"%1$s/certs",
				"response_types_supported":["code"],"subject_types_supported":["public"],"id_token_signing_alg_values_supported":["RS256"]}"""
				.formatted(issuer()));
	}

	private void token(HttpExchange exchange) throws IOException {
		String form = new String(exchange.getRequestBody().readAllBytes(), UTF_8);
		tokenRequests.add(exchange.getRequestHeaders().getFirst("Authorization") + " " + form);
		if (keycloakRefuses) {
			answer(exchange, 401, "{\"error\":\"unauthorized_client\"}");
			return;
		}
		answer(exchange, 200, "{\"access_token\":\"service-token-%d\",\"expires_in\":300,\"token_type\":\"Bearer\"}"
				.formatted(tokens.incrementAndGet()));
	}

	private void mail(HttpExchange exchange) throws IOException {
		var headers = exchange.getRequestHeaders();
		String body = new String(exchange.getRequestBody().readAllBytes(), UTF_8);
		mails.add(new MailRequest(headers.getFirst("Authorization"), headers.getFirst("Idempotency-Key"),
				headers.getFirst("X-Request-Id"), body));
		Integer status = nextAnswers.poll();
		if (status == null) {
			answer(exchange, 201, "{\"id\":\"5b0c6f0e-7a35-4d2c-9d5c-0f1a2b3c4d5e\",\"tracking\":false,\"erase_after_send\":true}");
		} else if (status == NO_ANSWER) {
			exchange.close();
		} else if (status != SILENCE) {
			// SkyNotify's problem body may name the recipient: it must not reach Place's log.
			answer(exchange, status, "{\"code\":\"server.error\",\"message\":" + body + "}");
		}
	}

	private static void answer(HttpExchange exchange, int status, String json) throws IOException {
		try (exchange) {
			byte[] body = json.getBytes(UTF_8);
			exchange.getResponseHeaders().set("Content-Type", "application/json");
			exchange.sendResponseHeaders(status, body.length);
			exchange.getResponseBody().write(body);
		}
	}
}
