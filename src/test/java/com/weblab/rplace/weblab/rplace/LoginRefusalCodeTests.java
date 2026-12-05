package com.weblab.rplace.weblab.rplace;

import com.icegreen.greenmail.junit5.GreenMailExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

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
				.andExpect(status().isOk())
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
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value("rate_limited"))
				.andExpect(jsonPath("$.message").value("Bu adrese 1 saat içinde en çok 5 giriş bağlantısı gönderilebilir! Lütfen 1 saat sonra tekrar deneyin!"));
	}

	@Test
	void anUnknownLinkIsLoginLinkInvalid() throws Exception {
		openLink(mockMvc, "bilinmeyen-baglanti")
				.andExpect(status().isOk())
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
