package com.weblab.rplace.weblab.rplace;

import com.icegreen.greenmail.junit5.GreenMailExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.sql.Timestamp;

import static com.weblab.rplace.weblab.rplace.MailLogin.openLink;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Every refusal of the mail login carries a code next to its message, for the frontend to
 * choose what to show (ErrorCodes): {"success":false,"message":"...","code":"..."}. The
 * answer stays 200, as the live frontend expects; a success has no code.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainer.class)
@ActiveProfiles("test")
class LoginRefusalCodeTests {

	@RegisterExtension
	static final GreenMailExtension smtp = MailLogin.smtpServer();

	@DynamicPropertySource
	static void mailServer(DynamicPropertyRegistry registry) {
		MailLogin.sendMailThrough(smtp, registry);
	}

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate database;

	@Test
	void aMailedLinkHasNoCode() throws Exception {
		askForALink("kod.yok@std.yildiz.edu.tr")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.message").value("Giriş bağlantısı gönderildi! Lütfen spam ve gereksiz kutuları dahil gelen kutunuzu kontrol ediniz!"))
				.andExpect(jsonPath("$.code").doesNotExist());
	}

	@Test
	void anAddressOutsideTheSchoolIsInvalidSchoolMail() throws Exception {
		askForALink("kisisel@gmail.com")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value("invalid_school_mail"));
		askForALink("")
				.andExpect(jsonPath("$.code").value("invalid_school_mail"));
	}

	@Test
	void theSixthLinkInAnHourIsRateLimited() throws Exception {
		for (int i = 0; i < 5; i++) {
			askForALink("kod.sinir@std.yildiz.edu.tr").andExpect(jsonPath("$.success").value(true));
		}

		askForALink("kod.sinir@std.yildiz.edu.tr")
				.andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value("rate_limited"))
				.andExpect(jsonPath("$.message").value("Bu adrese 1 saat içinde en çok 5 giriş bağlantısı gönderilebilir! Lütfen 1 saat sonra tekrar deneyin!"));
	}

	@Test
	void aNetworkWithAThousandLinksInAnHourIsRateLimited() throws Exception {
		// Asked from this address in the last hour, by other people (PLACE_LOGIN_LINKS_PER_IP_PER_HOUR's default),
		// but not in the last 10 minutes, which have a lower limit for everybody together.
		int someone = database.queryForObject("INSERT INTO users (school_mail) VALUES ('ag.sinir.diger@std.yildiz.edu.tr') RETURNING id", Integer.class);
		database.update("INSERT INTO user_tokens (user_id, token_hash, is_used, created_at, user_ip, kind) "
						+ "SELECT ?, 'ag-sinir-' || n, false, ?, '198.51.100.7', 'LINK' FROM generate_series(1, 999) n",
				someone, new Timestamp(System.currentTimeMillis() - 30 * 60_000));
		mockMvc.perform(post("/api/users/register").with(TraefikProxy.forwarding("198.51.100.7"))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"schoolMail\":\"ag.sinir.son@std.yildiz.edu.tr\"}"))
				.andExpect(status().isOk());

		mockMvc.perform(post("/api/users/register").with(TraefikProxy.forwarding("198.51.100.7"))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"schoolMail\":\"ag.sinir@std.yildiz.edu.tr\"}"))
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value("rate_limited"))
				.andExpect(jsonPath("$.message").value("Bu ağdan son 1 saatte çok fazla giriş bağlantısı istendi! Lütfen 1 saat sonra tekrar deneyin!"));
	}

	@Test
	void aLinkToAnAddressThatIsNoLongerASchoolAddressIsInvalidSchoolMail() throws Exception {
		String link = MailLogin.requestLink(mockMvc, smtp, "eski.okul@std.yildiz.edu.tr");
		database.update("UPDATE users SET school_mail = 'eski.okul@example.com' WHERE school_mail = 'eski.okul@std.yildiz.edu.tr'");

		openLink(mockMvc, link)
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value("invalid_school_mail"))
				.andExpect(cookie().doesNotExist("user_token"));
	}

	@Test
	void anUnknownLinkIsLoginLinkInvalid() throws Exception {
		openLink(mockMvc, "bilinmeyen-baglanti")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value("login_link_invalid"))
				.andExpect(cookie().doesNotExist("user_token"));
	}

	private ResultActions askForALink(String schoolMail) throws Exception {
		return mockMvc.perform(post("/api/users/register")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"schoolMail\":\"" + schoolMail + "\"}"));
	}
}
