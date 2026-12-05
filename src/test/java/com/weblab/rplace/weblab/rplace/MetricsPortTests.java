package com.weblab.rplace.weblab.rplace;

import com.weblab.rplace.weblab.rplace.core.configs.ManagementPortGuard;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Place's metrics are Prometheus text on the management port (MANAGEMENT_SERVER_PORT, 8081 in
 * production), which Traefik does not route. The API port has no metrics, and nothing else of
 * the actuator is open on the management port.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
// Tests leave the Prometheus registry out unless asked; production has it.
@AutoConfigureObservability(tracing = false)
@Import(PostgresTestcontainer.class)
@ActiveProfiles("test")
@TestPropertySource(properties = "management.server.port=0")
class MetricsPortTests {

	private final HttpClient http = HttpClient.newHttpClient();

	@LocalServerPort
	private int apiPort;

	@LocalManagementPort
	private int managementPort;

	@Test
	void theManagementPortServesTheMailCounters() throws Exception {
		HttpResponse<String> metrics = get(managementPort, "/actuator/prometheus");

		assertThat(metrics.statusCode()).isEqualTo(200);
		assertThat(metrics.body())
				.contains("place_mail_send_total{result=\"sent\"}")
				.contains("place_mail_send_total{result=\"failed\"}");
	}

	@Test
	void theApiPortHasNoMetrics() throws Exception {
		assertThat(managementPort).isNotEqualTo(apiPort);
		assertThat(get(apiPort, "/actuator/prometheus").statusCode()).isEqualTo(404);
		assertThat(get(apiPort, "/actuator").statusCode()).isIn(403, 404);
	}

	@Test
	void theManagementPortOpensNothingElse() throws Exception {
		assertThat(get(managementPort, "/actuator/env").statusCode()).isIn(403, 404);
		assertThat(get(managementPort, "/actuator/health").statusCode()).isIn(403, 404);
	}

	@Test
	void theApplicationRefusesMetricsOnTheApiPort() {
		assertThatThrownBy(() -> new ManagementPortGuard(8080, "8080")).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> new ManagementPortGuard(8080, "")).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> new ManagementPortGuard(8080, "sekiz")).isInstanceOf(IllegalStateException.class);
		new ManagementPortGuard(8080, "8081");
		new ManagementPortGuard(0, "0");
	}

	private HttpResponse<String> get(int port, String path) throws Exception {
		return http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET().build(),
				HttpResponse.BodyHandlers.ofString());
	}
}
