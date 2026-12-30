package com.weblab.rplace.weblab.rplace;

import com.weblab.rplace.weblab.rplace.business.abstracts.UserTokenService;
import com.weblab.rplace.weblab.rplace.business.concretes.UserTokenManager;
import com.weblab.rplace.weblab.rplace.core.utilities.mail.EmailService;
import com.weblab.rplace.weblab.rplace.core.utilities.mail.MailMayArriveResult;
import com.weblab.rplace.weblab.rplace.core.utilities.results.ErrorCodes;
import com.weblab.rplace.weblab.rplace.core.utilities.results.ErrorResult;
import com.weblab.rplace.weblab.rplace.core.utilities.results.SuccessResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntFunction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The limits of login mails (5 an hour to an address, PLACE_LOGIN_LINKS_PER_IP_PER_HOUR from a
 * network, PLACE_LOGIN_LINKS_PER_TEN_MINUTES and PLACE_LOGIN_LINKS_PER_DAY to everybody together)
 * hold for requests that arrive at the same moment, and nobody waits for another's mail.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class})
@ActiveProfiles("test")
@TestPropertySource(properties = {"place.login.links-per-ip-per-hour=7", "place.login.links-per-ten-minutes=12", "place.login.links-per-day=40"})
class LoginLinkLimitTests {

	private static final int REQUESTS = 20;

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate database;

	@Autowired
	private UserTokenService userTokens;

	@Autowired
	private TestClock clock;

	@MockitoBean
	private EmailService email;

	@BeforeEach
	void noLinksYet() {
		database.update("DELETE FROM user_tokens");
	}

	@AfterEach
	void resetClock() {
		clock.reset();
	}

	@Test
	void twentyRequestsAtOnceMailFiveLinksToOneAddress() throws Exception {
		assertThat(mailsOfRequestsAtOnce(i -> "ayni.adres@std.yildiz.edu.tr", i -> "198.51.100." + i)).isEqualTo(5);
	}

	@Test
	void twentyRequestsAtOnceMailNoMoreThanTheSettingFromOneNetwork() throws Exception {
		assertThat(mailsOfRequestsAtOnce(i -> "ayni.ag" + i + "@std.yildiz.edu.tr", i -> "203.0.113.70")).isEqualTo(7);
	}

	// Other people, each from a network of their own: neither of the other two limits holds them.
	@Test
	void twentyRequestsAtOnceMailNoMoreThanTheTotalOfTenMinutes() throws Exception {
		assertThat(mailsOfRequestsAtOnce(i -> "herkes" + i + "@std.yildiz.edu.tr", i -> "198.51.100." + i)).isEqualTo(12);

		askForALink("herkes.sonra@std.yildiz.edu.tr", "198.51.100.99")
				.andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.code").value("rate_limited"))
				.andExpect(jsonPath("$.message").value("Şu an çok istek var, biraz sonra yeniden dene."));

		clock.advance(Duration.ofMinutes(11));
		askForALink("herkes.sonra@std.yildiz.edu.tr", "198.51.100.99").andExpect(status().isOk());
	}

	@Test
	void twentyRequestsAtOnceMailNoMoreThanTheTotalOfADay() throws Exception {
		database.update("INSERT INTO user_tokens (token_hash, is_used, created_at, user_ip, kind) "
						+ "SELECT 'bugun-' || n, true, ?, '203.0.113.' || n, 'LINK' FROM generate_series(1, 35) n",
				new Timestamp(System.currentTimeMillis() - Duration.ofHours(23).toMillis()));

		assertThat(mailsOfRequestsAtOnce(i -> "gun" + i + "@std.yildiz.edu.tr", i -> "198.51.100." + i)).isEqualTo(5);

		askForALink("gun.sonra@std.yildiz.edu.tr", "198.51.100.99")
				.andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.message").value("Şu an çok istek var, biraz sonra yeniden dene."));
	}

	@Test
	void onlyALinkWhoseMailCertainlyDidNotGoIsTakenBack() throws Exception {
		String refused = "posta.red@std.yildiz.edu.tr";
		when(email.sendLoginLink(anyString(), anyString())).thenReturn(new ErrorResult("no", ErrorCodes.MAIL_NOT_SENT));
		for (int i = 0; i < 6; i++) {
			askForALink(refused, "203.0.113.71").andExpect(status().isServiceUnavailable());
		}
		assertThat(links(refused)).isZero();

		String unknown = "posta.belirsiz@std.yildiz.edu.tr";
		when(email.sendLoginLink(anyString(), anyString())).thenReturn(new MailMayArriveResult());
		askForALink(unknown, "203.0.113.71")
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("mail_not_sent"));
		assertThat(links(unknown)).isEqualTo(1);
	}

	// The process died between the row and the mail: nobody takes the row back.
	@Test
	void aLinkThatWasNeverMailedStopsCountingAfterAnHour() throws Exception {
		String address = "surec.oldu@std.yildiz.edu.tr";
		when(email.sendLoginLink(anyString(), anyString())).thenReturn(new SuccessResult());
		for (int i = 0; i < 5; i++) {
			assertThat(userTokens.reserveLoginLink(address, "203.0.113.72", "gitmeyen-" + i).isSuccess()).isTrue();
		}

		askForALink(address, "203.0.113.72").andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value("rate_limited"));

		clock.advance(Duration.ofMinutes(61));
		askForALink(address, "203.0.113.72").andExpect(status().isOk());
	}

	@Test
	void aLimitThatIsNotPositiveStopsTheStart() {
		assertThatThrownBy(() -> new UserTokenManager(null, null, null, Clock.systemUTC(), 0, 1, 1))
				.isInstanceOf(IllegalStateException.class).hasMessageContaining("PLACE_LOGIN_LINKS_PER_IP_PER_HOUR");
		assertThatThrownBy(() -> new UserTokenManager(null, null, null, Clock.systemUTC(), 1, 0, 1))
				.isInstanceOf(IllegalStateException.class).hasMessageContaining("PLACE_LOGIN_LINKS_PER_TEN_MINUTES");
		assertThatThrownBy(() -> new UserTokenManager(null, null, null, Clock.systemUTC(), 1, 1, -1))
				.isInstanceOf(IllegalStateException.class).hasMessageContaining("PLACE_LOGIN_LINKS_PER_DAY");
	}

	/**
	 * How many mails went. No mail is done before every request is either refused or sending its own,
	 * so a limit that counts only finished mails lets all of them through, and one that makes a
	 * request wait for another's mail runs into the time limit.
	 */
	private int mailsOfRequestsAtOnce(IntFunction<String> address, IntFunction<String> network) throws Exception {
		AtomicInteger mails = new AtomicInteger();
		CountDownLatch decided = new CountDownLatch(REQUESTS);
		when(email.sendLoginLink(anyString(), anyString())).thenAnswer(invocation -> {
			mails.incrementAndGet();
			decided.countDown();
			assertThat(decided.await(30, TimeUnit.SECONDS)).as("every request decided while the mails are on their way").isTrue();
			return new SuccessResult();
		});

		List<Integer> statuses = new ArrayList<>();
		try (var people = Executors.newFixedThreadPool(REQUESTS)) {
			List<Future<Integer>> answers = new ArrayList<>();
			for (int i = 1; i <= REQUESTS; i++) {
				int person = i;
				answers.add(people.submit(() -> {
					int answer = askForALink(address.apply(person), network.apply(person)).andReturn().getResponse().getStatus();
					if (answer != 200) {
						decided.countDown();
					}
					return answer;
				}));
			}
			for (Future<Integer> answer : answers) {
				statuses.add(answer.get(60, TimeUnit.SECONDS));
			}
		}

		assertThat(statuses).containsOnly(200, 429);
		assertThat(statuses.stream().filter(answer -> answer == 200)).hasSize(mails.get());
		return mails.get();
	}

	private ResultActions askForALink(String schoolMail, String network) throws Exception {
		return mockMvc.perform(post("/api/users/register").with(TraefikProxy.forwarding(network))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"schoolMail\":\"" + schoolMail + "\"}"));
	}

	private Integer links(String address) {
		return database.queryForObject("SELECT count(*) FROM user_tokens t JOIN users u ON u.id = t.user_id WHERE u.school_mail = ?",
				Integer.class, address);
	}
}
