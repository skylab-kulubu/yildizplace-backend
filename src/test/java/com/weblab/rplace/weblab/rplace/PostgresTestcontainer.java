package com.weblab.rplace.weblab.rplace;

import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A real Postgres 17 (the production major version) for tests that boot the
 * application. The test JVM starts one server; every application context gets
 * an empty database of its own on it, which the application migrates as it
 * starts. A test that works on the server itself starts its own container.
 */
@TestConfiguration(proxyBeanMethods = false)
public class PostgresTestcontainer {

	private static final AtomicInteger DATABASES = new AtomicInteger();

	/** Started by the first context; Testcontainers removes it when the JVM ends. */
	private static final class Server {

		// Data on tmpfs: nothing to keep, and faster. Spring keeps up to 32 contexts
		// open, each with a pool of up to 10 connections.
		private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine")
				.withTmpFs(Map.of("/var/lib/postgresql/data", "rw"))
				.withCommand("postgres", "-c", "fsync=off", "-c", "max_connections=400");

		static {
			POSTGRES.start();
		}

	}

	@Bean
	JdbcConnectionDetails postgres() {
		PostgreSQLContainer server = Server.POSTGRES;
		String name = "context_" + DATABASES.incrementAndGet();
		new JdbcTemplate(new DriverManagerDataSource(server.getJdbcUrl(), server.getUsername(), server.getPassword()))
				.execute("CREATE DATABASE " + name);
		String url = "jdbc:postgresql://" + server.getHost() + ":"
				+ server.getMappedPort(PostgreSQLContainer.POSTGRESQL_PORT) + "/" + name;
		return new JdbcConnectionDetails() {

			@Override
			public String getJdbcUrl() {
				return url;
			}

			@Override
			public String getUsername() {
				return server.getUsername();
			}

			@Override
			public String getPassword() {
				return server.getPassword();
			}

		};
	}

}
