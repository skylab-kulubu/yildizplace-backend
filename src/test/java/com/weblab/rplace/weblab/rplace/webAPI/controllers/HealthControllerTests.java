package com.weblab.rplace.weblab.rplace.webAPI.controllers;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;

import javax.sql.DataSource;
import java.net.ServerSocket;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** GET /health answers 503 whenever the database does not answer in time; HealthTests covers 200 over HTTP. */
class HealthControllerTests {

	private final List<HealthController> controllers = new ArrayList<>();
	private final CountDownLatch release = new CountDownLatch(1);

	@AfterEach
	void stop() {
		release.countDown();
		controllers.forEach(HealthController::stop);
	}

	private HealthController controller(DataSource dataSource, Duration timeout) {
		HealthController controller = new HealthController(dataSource, timeout);
		controllers.add(controller);
		return controller;
	}

	@Test
	void aDatabaseThatCannotBeReachedIs503() throws Exception {
		DataSource dataSource = mock(DataSource.class);
		when(dataSource.getConnection()).thenThrow(new SQLException("connection refused"));

		var response = controller(dataSource, HealthController.TIMEOUT).health();

		assertThat(response.getStatusCode().value()).isEqualTo(503);
		assertThat(response.getBody()).isEqualTo(Map.of("status", "unavailable"));
		assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
	}

	@Test
	void aConnectionThatIsNotValidIs503AndIsClosed() throws Exception {
		DataSource dataSource = mock(DataSource.class);
		Connection connection = mock(Connection.class);
		when(dataSource.getConnection()).thenReturn(connection);
		when(connection.isValid(anyInt())).thenReturn(false);

		var response = controller(dataSource, HealthController.TIMEOUT).health();

		assertThat(response.getStatusCode().value()).isEqualTo(503);
		verify(connection).close();
	}

	@Test
	void aValidConnectionIs200() throws Exception {
		DataSource dataSource = mock(DataSource.class);
		Connection connection = mock(Connection.class);
		when(dataSource.getConnection()).thenReturn(connection);
		when(connection.isValid(anyInt())).thenReturn(true);

		var response = controller(dataSource, HealthController.TIMEOUT).health();

		assertThat(response.getStatusCode().value()).isEqualTo(200);
		assertThat(response.getBody()).isEqualTo(Map.of("status", "ok"));
	}

	@Test
	void withoutADatabaseItsOwnConnectionIs503WithinTheTimeout() throws Exception {
		int closedPort;
		try (ServerSocket socket = new ServerSocket(0)) {
			closedPort = socket.getLocalPort();
		}
		HealthController health = new HealthController(new JdbcConnectionDetails() {
			@Override
			public String getJdbcUrl() {
				return "jdbc:postgresql://127.0.0.1:" + closedPort + "/yok";
			}

			@Override
			public String getUsername() {
				return "yok";
			}

			@Override
			public String getPassword() {
				return "yok";
			}
		});
		controllers.add(health);

		long started = System.nanoTime();
		assertThat(health.health().getStatusCode().value()).isEqualTo(503);
		assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(4));
	}

	@Test
	void aDatabaseThatDoesNotAnswerIs503WithinTheTimeout() throws Exception {
		DataSource dataSource = mock(DataSource.class);
		when(dataSource.getConnection()).thenAnswer(invocation -> {
			release.await();
			throw new SQLException("no answer");
		});
		HealthController health = controller(dataSource, Duration.ofMillis(200));

		long started = System.nanoTime();
		var first = health.health();
		var second = health.health();
		var third = health.health();
		long tookMillis = Duration.ofNanos(System.nanoTime() - started).toMillis();

		assertThat(first.getStatusCode().value()).isEqualTo(503);
		assertThat(second.getStatusCode().value()).isEqualTo(503);
		assertThat(third.getStatusCode().value()).isEqualTo(503);
		// Three probes, each bounded by 200 ms (the third is refused at once: thread and slot taken).
		assertThat(tookMillis).isLessThan(2_000);
	}
}
