package com.weblab.rplace.weblab.rplace;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The migrations (db/migration) on an empty database and on one from before them. That the
 * migrated schema matches the entities is checked by every test that starts the application
 * (ddl-auto=validate).
 */
@Testcontainers
class SchemaMigrationTests {

	@Container
	private static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

	private DriverManagerDataSource dataSource;

	private JdbcTemplate database;

	@BeforeEach
	void anEmptyDatabase() {
		String name = "db_" + UUID.randomUUID().toString().replace("-", "");
		new JdbcTemplate(connectionTo(postgres.getDatabaseName())).execute("CREATE DATABASE " + name);
		dataSource = connectionTo(name);
		database = new JdbcTemplate(dataSource);
	}

	@Test
	void twoCopiesStartingTogetherOnAnEmptyDatabaseBuildItOnce() {
		var first = CompletableFuture.supplyAsync(this::migrate);
		var second = CompletableFuture.supplyAsync(this::migrate);

		assertThat(first.join().migrationsExecuted + second.join().migrationsExecuted).isEqualTo(2);
		assertThat(versions()).containsExactly("1", "2");
	}

	@Test
	void aDatabaseFromBeforeTheMigrationsKeepsItsRows() {
		buildAsBeforeTheMigrations();
		account("ayse.yilmaz@std.yildiz.edu.tr");
		account("Ali.Kaya@std.yildiz.edu.tr");

		migrate();

		// Taken as being at version 1, not built again.
		assertThat(database.queryForList("SELECT type FROM flyway_schema_history ORDER BY installed_rank", String.class))
				.containsExactly("BASELINE", "SQL");
		assertThat(addresses()).containsExactly("Ali.Kaya@std.yildiz.edu.tr", "ayse.yilmaz@std.yildiz.edu.tr");
		assertThatThrownBy(() -> account("ali.kaya@std.yildiz.edu.tr")).hasMessageContaining("users_school_mail_key");
	}

	@Test
	void aRepeatedSchoolMailStopsTheStartAndChangesNothing() {
		buildAsBeforeTheMigrations();
		account("ayse.yilmaz@std.yildiz.edu.tr");
		account("Ayse.Yilmaz@std.yildiz.edu.tr");

		assertThatThrownBy(this::migrate).isInstanceOf(FlywayException.class)
				.hasMessageContaining("1 school addresses have more than one account")
				// The log gets the number, not the address.
				.hasMessageNotContaining("std.yildiz.edu.tr");
		assertThat(addresses()).hasSize(2);
		assertThat(versions()).containsExactly("1");

		// Once a person has left one of them, the next start goes through.
		database.update("DELETE FROM users WHERE school_mail = 'Ayse.Yilmaz@std.yildiz.edu.tr'");
		migrate();
		assertThat(versions()).containsExactly("1", "2");
	}

	/** Version 1 without Flyway's own table: what Hibernate had built. */
	private void buildAsBeforeTheMigrations() {
		Flyway.configure().dataSource(dataSource).target("1").load().migrate();
		database.execute("DROP TABLE flyway_schema_history");
	}

	/** As the application does it (application.properties). */
	private MigrateResult migrate() {
		return Flyway.configure().dataSource(dataSource).baselineOnMigrate(true).baselineVersion("1").load().migrate();
	}

	private void account(String schoolMail) {
		database.update("INSERT INTO users (school_mail) VALUES (?)", schoolMail);
	}

	private List<String> addresses() {
		return database.queryForList("SELECT school_mail FROM users ORDER BY school_mail COLLATE \"C\"", String.class);
	}

	private List<String> versions() {
		return database.queryForList("SELECT version FROM flyway_schema_history WHERE success ORDER BY installed_rank", String.class);
	}

	private static DriverManagerDataSource connectionTo(String databaseName) {
		String url = "jdbc:postgresql://" + postgres.getHost() + ":" + postgres.getMappedPort(5432) + "/" + databaseName;
		return new DriverManagerDataSource(url, postgres.getUsername(), postgres.getPassword());
	}

}
