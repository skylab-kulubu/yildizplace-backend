package com.weblab.rplace.weblab.rplace.webAPI.controllers;

import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** GET /health answers 503 whenever the database does not answer; HealthTests covers 200 over HTTP. */
class HealthControllerTests {

	@Test
	void aDatabaseThatCannotBeReachedIs503() throws Exception {
		DataSource dataSource = mock(DataSource.class);
		when(dataSource.getConnection()).thenThrow(new SQLException("connection refused"));

		var response = new HealthController(dataSource).health();

		assertThat(response.getStatusCode().value()).isEqualTo(503);
		assertThat(response.getBody()).isEqualTo(Map.of("status", "unavailable"));
		assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
	}

	@Test
	void aConnectionThatIsNotValidIs503AndIsClosed() throws Exception {
		DataSource dataSource = mock(DataSource.class);
		Connection connection = mock(Connection.class);
		when(dataSource.getConnection()).thenReturn(connection);
		when(connection.isValid(HealthController.DATABASE_TIMEOUT_SECONDS)).thenReturn(false);

		var response = new HealthController(dataSource).health();

		assertThat(response.getStatusCode().value()).isEqualTo(503);
		verify(connection).close();
	}

	@Test
	void aValidConnectionIs200() throws Exception {
		DataSource dataSource = mock(DataSource.class);
		Connection connection = mock(Connection.class);
		when(dataSource.getConnection()).thenReturn(connection);
		when(connection.isValid(HealthController.DATABASE_TIMEOUT_SECONDS)).thenReturn(true);

		var response = new HealthController(dataSource).health();

		assertThat(response.getStatusCode().value()).isEqualTo(200);
		assertThat(response.getBody()).isEqualTo(Map.of("status", "ok"));
	}
}
