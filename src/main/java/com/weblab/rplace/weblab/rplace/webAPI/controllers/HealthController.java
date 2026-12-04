package com.weblab.rplace.weblab.rplace.webAPI.controllers;

import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Map;

/**
 * Liveness and readiness for the proxy, the deploy and the CI probe: 200 when the
 * database answers within two seconds, otherwise 503. Public, no session; the body
 * says only ok or unavailable, never why.
 */
@RestController
@RequiredArgsConstructor
public class HealthController {

    static final int DATABASE_TIMEOUT_SECONDS = 2;

    private final DataSource dataSource;

    @GetMapping("/health")
    public ResponseEntity<Map<String, String>> health() {
        boolean databaseUp;
        try (Connection connection = dataSource.getConnection()) {
            databaseUp = connection.isValid(DATABASE_TIMEOUT_SECONDS);
        } catch (SQLException | RuntimeException e) {
            databaseUp = false;
        }
        return ResponseEntity.status(databaseUp ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE)
                .cacheControl(CacheControl.noStore())
                .body(Map.of("status", databaseUp ? "ok" : "unavailable"));
    }
}
