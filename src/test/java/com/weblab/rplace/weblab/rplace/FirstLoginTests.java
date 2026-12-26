package com.weblab.rplace.weblab.rplace;

import com.weblab.rplace.weblab.rplace.business.abstracts.UserService;
import com.weblab.rplace.weblab.rplace.entities.Role;
import com.weblab.rplace.weblab.rplace.entities.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** A person's account opens once (UserService.findOrCreateUser). */
@SpringBootTest
@ActiveProfiles("test")
@Import(PostgresTestcontainer.class)
class FirstLoginTests {

	@Autowired
	private UserService users;

	@Autowired
	private JdbcTemplate database;

	@Autowired
	private PlatformTransactionManager transactions;

	@Test
	void aFirstLoginOpensAnAccountWithTheUserRole() {
		User opened = users.findOrCreateUser("ilk.giris@std.yildiz.edu.tr");

		assertThat(opened.getSchoolMail()).isEqualTo("ilk.giris@std.yildiz.edu.tr");
		assertThat(opened.getAuthorities()).extracting(Object::toString).containsExactly(Role.ROLE_USER.name());
		assertThat(users.findOrCreateUser("ilk.giris@std.yildiz.edu.tr").getId()).isEqualTo(opened.getId());
	}

	@Test
	void aFirstLoginDuringAnothersOpensNoSecondAccount() throws Exception {
		String schoolMail = "iki.sekme@std.yildiz.edu.tr";
		CompletableFuture<User> second = new TransactionTemplate(transactions).execute(status -> {
			// Another copy of the application has just opened the account and has not committed yet.
			database.update("WITH u AS (INSERT INTO users (school_mail) VALUES (?) RETURNING id) "
					+ "INSERT INTO authorities (user_id, role) SELECT id, 'ROLE_USER' FROM u", schoolMail);
			var login = CompletableFuture.supplyAsync(() -> users.findOrCreateUser(schoolMail));
			waitUntilALoginWaits();
			return login;
		});

		int account = database.queryForObject("SELECT id FROM users WHERE school_mail = ?", Integer.class, schoolMail);
		assertThat(second.get(10, TimeUnit.SECONDS).getId()).isEqualTo(account);
	}

	@Test
	void anAccountStoredWithCapitalsIsTheSameAccount() {
		int account = database.queryForObject(
				"INSERT INTO users (school_mail) VALUES ('Buyuk.Harf@std.yildiz.edu.tr') RETURNING id", Integer.class);

		assertThat(users.findOrCreateUser("buyuk.harf@std.yildiz.edu.tr").getId()).isEqualTo(account);
	}

	private void waitUntilALoginWaits() {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
		// Only this database: the server has the other contexts' too.
		while (database.queryForObject("SELECT count(*) FROM pg_locks JOIN pg_stat_activity USING (pid) "
				+ "WHERE NOT granted AND datname = current_database()", Integer.class) == 0) {
			assertThat(System.nanoTime()).as("the login should wait for the open transaction").isLessThan(deadline);
			Thread.onSpinWait();
		}
	}

}
