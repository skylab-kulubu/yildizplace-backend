package com.weblab.rplace.weblab.rplace.webAPI.controllers;

import com.zaxxer.hikari.HikariDataSource;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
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
 * <p>The check has one connection of its own, apart from the application's pool: requests
 * that wait for a slow mail server hold that pool's connections, and a busy application is
 * not one to be replaced (the image's HEALTHCHECK stops a container that keeps failing).
 * The two seconds bound the whole check. It runs on its own single thread with a one-slot
 * queue, so probes during a slow database never pile up threads; a probe that finds both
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
    public HealthController(JdbcConnectionDetails database) {
        this(ownConnection(database), TIMEOUT);
    }

    HealthController(DataSource dataSource, Duration timeout) {
        this.dataSource = dataSource;
        this.timeout = timeout;
    }

    // Kept open between checks and opened again by itself after a failure. The socket timeout frees
    // the thread when the database's host is gone without a word.
    private static HikariDataSource ownConnection(JdbcConnectionDetails database) {
        HikariDataSource own = new HikariDataSource();
        own.setPoolName("health");
        own.setDriverClassName(database.getDriverClassName());
        own.setJdbcUrl(database.getJdbcUrl());
        own.setUsername(database.getUsername());
        own.setPassword(database.getPassword());
        own.setMaximumPoolSize(1);
        own.setConnectionTimeout(TIMEOUT.toMillis());
        own.setValidationTimeout(TIMEOUT.toMillis() / 2);
        String seconds = String.valueOf(TIMEOUT.toSeconds());
        own.addDataSourceProperty("connectTimeout", seconds);
        own.addDataSourceProperty("loginTimeout", seconds);
        own.addDataSourceProperty("socketTimeout", seconds);
        return own;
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
        if (dataSource instanceof HikariDataSource own) {
            own.close();
        }
    }
}
