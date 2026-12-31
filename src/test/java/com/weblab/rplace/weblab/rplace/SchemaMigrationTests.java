package com.weblab.rplace.weblab.rplace;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DelegatingDataSource;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import javax.sql.DataSource;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The migrations (db/migration) on an empty database and on one from before them, and that they
 * build what the entities describe.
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

		assertThat(first.join().migrationsExecuted + second.join().migrationsExecuted).isEqualTo(5);
		assertThat(versions()).containsExactly("1", "2", "3", "4", "5");
	}

	// What two copies starting together meet now and then, here every time: the other one builds the
	// schema after this one has looked for Flyway's table and before it looks whether the schema is empty.
	@Test
	void aCopyThatFindsTheSchemaBuiltWhileItStartsGoesOn() {
		var other = new AtomicReference<MigrateResult>();
		var overtaken = new DelegatingDataSource(dataSource) {
			@Override
			public Connection getConnection() throws SQLException {
				var connection = super.getConnection();
				return (Connection) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{Connection.class}, (proxy, method, arguments) -> {
					boolean asksWhetherEmpty = method.getName().equals("prepareStatement") && ((String) arguments[0]).contains("pg_proc");
					if (asksWhetherEmpty && other.get() == null) {
						other.set(migrate());
					}
					try {
						return method.invoke(connection, arguments);
					} catch (InvocationTargetException failed) {
						throw failed.getCause();
					}
				});
			}
		};

		var overtakenResult = asTheApplicationDoes(overtaken).migrate();

		assertThat(other.get().migrationsExecuted).isEqualTo(5);
		assertThat(overtakenResult.migrationsExecuted).isZero();
		assertThat(versions()).containsExactly("1", "2", "3", "4", "5");
	}

	@Test
	void aDatabaseFromBeforeTheMigrationsKeepsItsRows() {
		buildAsBeforeTheMigrations();
		account("ayse.yilmaz@std.yildiz.edu.tr");
		account("Ali.Kaya@std.yildiz.edu.tr");

		migrateFromBeforeTheMigrations();

		// Taken as being at version 1, not built again.
		assertThat(database.queryForList("SELECT type FROM flyway_schema_history ORDER BY installed_rank", String.class))
				.containsExactly("BASELINE", "SQL", "SQL", "SQL", "SQL");
		// Addresses only lose their capitals: the version before the migrations looks them up in lowercase.
		assertThat(addresses()).containsExactly("ali.kaya@std.yildiz.edu.tr", "ayse.yilmaz@std.yildiz.edu.tr");
		assertThatThrownBy(() -> account("Ali.Kaya@std.yildiz.edu.tr")).hasMessageContaining("users_school_mail_key");
	}

	@Test
	void aDatabaseFromBeforeTheMigrationsStopsTheStartUnlessItIsAskedFor() {
		buildAsBeforeTheMigrations();
		account("Ali.Kaya@std.yildiz.edu.tr");

		assertThatThrownBy(this::migrate).isInstanceOf(FlywayException.class)
				.hasMessageContaining("no schema history table");
		assertThat(addresses()).containsExactly("Ali.Kaya@std.yildiz.edu.tr");
	}

	@Test
	void aRepeatedSchoolMailStopsTheStartAndChangesNothing() {
		buildAsBeforeTheMigrations();
		account("ayse.yilmaz@std.yildiz.edu.tr");
		account("Ayse.Yilmaz@std.yildiz.edu.tr");

		assertThatThrownBy(this::migrateFromBeforeTheMigrations).isInstanceOf(FlywayException.class)
				.hasMessageContaining("1 school addresses have more than one account")
				// The log gets the number, not the address.
				.hasMessageNotContaining("std.yildiz.edu.tr");
		assertThat(addresses()).hasSize(2);
		assertThat(versions()).containsExactly("1");

		// Once a person has left one of them, the next start goes through.
		database.update("DELETE FROM users WHERE school_mail = 'Ayse.Yilmaz@std.yildiz.edu.tr'");
		migrate();
		assertThat(versions()).containsExactly("1", "2", "3", "4", "5");
	}

	// Left behind by ddl-auto=update: a CHECK from a shorter list of roles, or the same list as a
	// dump and restore writes it.
	@ParameterizedTest
	@ValueSource(strings = {"role IN ('ROLE_USER', 'ROLE_ADMIN')",
			"(role)::text = ANY (ARRAY[('ROLE_USER'::character varying)::text, ('ROLE_ADMIN'::character varying)::text, ('ROLE_MODERATOR'::character varying)::text])"})
	void aDatabaseFromBeforeTheMigrationsEndsWithTheConstraintsOfANewOne(String roles) {
		migrate();
		var ofANewOne = constraints();

		anEmptyDatabase();
		buildAsBeforeTheMigrations();
		database.execute("ALTER TABLE authorities DROP CONSTRAINT authorities_role_check, "
				+ "ADD CONSTRAINT authorities_role_check CHECK (" + roles + ")");
		assertThat(constraints()).isNotEqualTo(ofANewOne);

		migrateFromBeforeTheMigrations();
		assertThat(constraints()).containsExactlyElementsOf(ofANewOne);
	}

	@Test
	void aRoleTheApplicationDoesNotKnowStopsTheStartAndChangesNothing() {
		buildAsBeforeTheMigrations();
		database.execute("ALTER TABLE authorities DROP CONSTRAINT authorities_role_check");
		account("Ali.Kaya@std.yildiz.edu.tr");
		database.update("INSERT INTO authorities (user_id, role) SELECT id, 'ROLE_OLD' FROM users");

		assertThatThrownBy(this::migrateFromBeforeTheMigrations).isInstanceOf(FlywayException.class).hasMessageContaining("authorities_role_check");
		assertThat(addresses()).containsExactly("Ali.Kaya@std.yildiz.edu.tr");
		assertThat(versions()).containsExactly("1", "2");
	}

	// A start cut off while it built an index without a transaction leaves an invalid one behind.
	@Test
	void theIndexesOfThePixelLogAreBuiltAgainAfterAStartThatWasCutOff() {
		Flyway.configure().configuration(configured(dataSource)).target("4").load().migrate();
		database.execute("CREATE INDEX pixel_logs_placed_at_idx ON pixel_logs (placed_at)");
		database.execute("UPDATE pg_index SET indisvalid = false WHERE indexrelid = 'pixel_logs_placed_at_idx'::regclass");

		migrate();

		assertThat(database.queryForList("""
				SELECT indexrelid::regclass || ' ' || indisvalid FROM pg_index
				WHERE indrelid = 'pixel_logs'::regclass AND NOT indisprimary ORDER BY 1""", String.class))
				.containsExactly("pixel_logs_pixel_id_placed_at_idx true", "pixel_logs_placed_at_idx true");
	}

	// A rollback: the version before the migrations opens on this schema with ddl-auto=update.
	@Test
	void hibernatesUpdateFindsNothingToAdd() {
		migrate();
		var columns = columns();
		var constraints = constraints();

		hibernate("update");

		assertThat(columns()).containsExactlyElementsOf(columns);
		assertThat(constraints()).containsExactlyElementsOf(constraints);
	}

	// More than ddl-auto=validate looks at: lengths and NOT NULL too.
	@Test
	void theMigrationsBuildTheColumnsHibernateWould() {
		migrate();
		var migrated = columns();

		anEmptyDatabase();
		hibernate("create");

		assertThat(migrated).containsExactlyElementsOf(columns());
	}

	private void hibernate(String ddlAuto) {
		var hibernate = new LocalContainerEntityManagerFactoryBean();
		hibernate.setDataSource(dataSource);
		hibernate.setPackagesToScan("com.weblab.rplace.weblab.rplace");
		hibernate.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
		hibernate.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", ddlAuto));
		hibernate.afterPropertiesSet();
		hibernate.destroy();
	}

	private List<String> constraints() {
		return database.queryForList("""
				SELECT concat_ws(' ', conrelid::regclass, conname, pg_get_constraintdef(oid))
				FROM pg_constraint WHERE connamespace = 'public'::regnamespace AND conrelid <> 0
				ORDER BY conrelid::regclass::text, conname
				""", String.class);
	}

	private List<String> columns() {
		return database.queryForList("""
				SELECT concat_ws(' ', table_name, column_name, data_type, character_maximum_length, datetime_precision, is_nullable)
				FROM information_schema.columns WHERE table_schema = 'public' AND table_name <> 'flyway_schema_history'
				ORDER BY table_name, column_name""", String.class);
	}

	/** Version 1 without Flyway's own table: what Hibernate had built. */
	private void buildAsBeforeTheMigrations() {
		Flyway.configure().dataSource(dataSource).target("1").load().migrate();
		database.execute("DROP TABLE flyway_schema_history");
	}

	private MigrateResult migrate() {
		return asTheApplicationDoes(dataSource).migrate();
	}

	private static Flyway asTheApplicationDoes(DataSource database) {
		return configured(database).load();
	}

	/** The one setting of Flyway's own in application.properties (spring.flyway.postgresql.transactional-lock). */
	private static FluentConfiguration configured(DataSource database) {
		return Flyway.configure().configuration(Map.of("flyway.postgresql.transactional.lock", "false")).dataSource(database);
	}

	/** With SPRING_FLYWAY_BASELINE_ON_MIGRATE=true (README, "Veritabanı şeması"). */
	private MigrateResult migrateFromBeforeTheMigrations() {
		return configured(dataSource).baselineOnMigrate(true).load().migrate();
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
