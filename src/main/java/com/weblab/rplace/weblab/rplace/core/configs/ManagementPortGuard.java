package com.weblab.rplace.weblab.rplace.core.configs;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * The metrics must stay off the API port, which Traefik publishes: the application does not start
 * when MANAGEMENT_SERVER_PORT is missing or the same as SERVER_PORT (0, a random port, is fine).
 */
@Component
public class ManagementPortGuard {

    public ManagementPortGuard(@Value("${server.port:8080}") int serverPort,
                               @Value("${management.server.port:}") String managementPort) {
        if (managementPort.isBlank()) {
            throw new IllegalStateException("MANAGEMENT_SERVER_PORT is missing: the metrics would be on the API port");
        }
        int port;
        try {
            port = Integer.parseInt(managementPort.trim());
        } catch (NumberFormatException e) {
            throw new IllegalStateException("MANAGEMENT_SERVER_PORT is not a port number");
        }
        if (port != 0 && port == serverPort) {
            throw new IllegalStateException("MANAGEMENT_SERVER_PORT is SERVER_PORT: the metrics would be on the API port");
        }
    }
}
