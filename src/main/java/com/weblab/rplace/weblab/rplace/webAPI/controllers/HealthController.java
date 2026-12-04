package com.weblab.rplace.weblab.rplace.webAPI.controllers;

import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.sql.DataSource;
import java.sql.Connection;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Liveness and readiness for the proxy, the deploy and the CI probe: 200 when the
 * database answers within two seconds, otherwise 503. Public, no session; the body
 * says only ok or unavailable, never why.
 *
 * <p>The two seconds bound the whole check, borrowing a connection included: with
 * the pool exhausted, getConnection() would wait for the pool's connectionTimeout
 * (Hikari: 30 s). The check runs on its own single thread with a one-slot queue, so
 * probes during a slow database never pile up threads; a probe that finds both
 * taken answers 503 at once.
 */
@RestController
public class HealthController {

    static final Duration TIMEOUT = Duration.ofSeconds(2);

    private final DataSource dataSource;
    private final Duration timeout;
    private final ThreadPoolExecutor executor = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(1), runnable -> {
                Thread thread = new Thread(runnable, "health-check");
                thread.setDaemon(true);
                return thread;
            }, new ThreadPoolExecutor.AbortPolicy());

    @Autowired
    public HealthController(DataSource dataSource) {
        this(dataSource, TIMEOUT);
    }

    HealthController(DataSource dataSource, Duration timeout) {
        this.dataSource = dataSource;
        this.timeout = timeout;
    }

    @GetMapping("/health")
    public ResponseEntity<Map<String, String>> health() {
        boolean databaseUp = databaseAnswers();
        return ResponseEntity.status(databaseUp ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE)
                .cacheControl(CacheControl.noStore())
                .body(Map.of("status", databaseUp ? "ok" : "unavailable"));
    }

    private boolean databaseAnswers() {
        Future<Boolean> check;
        try {
            check = executor.submit(this::ping);
        } catch (RuntimeException e) {
            return false;
        }
        try {
            return check.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            check.cancel(true);
            return false;
        } catch (Exception e) {
            check.cancel(true);
            return false;
        }
    }

    private boolean ping() {
        int seconds = (int) Math.max(1, timeout.toSeconds());
        try (Connection connection = dataSource.getConnection()) {
            return connection.isValid(seconds);
        } catch (Exception e) {
            return false;
        }
    }

    @PreDestroy
    void stop() {
        executor.shutdownNow();
    }
}
