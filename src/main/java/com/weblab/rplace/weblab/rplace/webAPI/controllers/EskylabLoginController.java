package com.weblab.rplace.weblab.rplace.webAPI.controllers;

import com.weblab.rplace.weblab.rplace.business.abstracts.EskylabLoginService;
import com.weblab.rplace.weblab.rplace.business.constants.Messages;
import com.weblab.rplace.weblab.rplace.core.security.AllowedOrigins;
import com.weblab.rplace.weblab.rplace.core.security.ClientIp;
import com.weblab.rplace.weblab.rplace.core.security.PlaceSessions;
import com.weblab.rplace.weblab.rplace.core.security.RandomTokens;
import com.weblab.rplace.weblab.rplace.core.utilities.results.ErrorCodes;
import com.weblab.rplace.weblab.rplace.core.utilities.results.ErrorResult;
import com.weblab.rplace.weblab.rplace.core.utilities.results.Result;
import com.weblab.rplace.weblab.rplace.entities.SessionSource;
import com.weblab.rplace.weblab.rplace.entities.UserToken;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.time.Duration;
import java.util.regex.Pattern;

/**
 * The e-skylab login as a browser sees it (ADR 0060): /login sends it to Keycloak,
 * Keycloak sends it back to /callback, and the callback sends it to the frontend,
 * logged in with the user_token cookie or with ?sso=none / ?sso=error. /logout ends
 * the Place session and, for a session opened with e-skylab, the e-skylab one too.
 */
@RestController
@RequestMapping("api/auth/eskylab")
@RequiredArgsConstructor
public class EskylabLoginController {

    // Ties a login to the browser that started it (against login CSRF). The __Host- prefix
    // keeps other subdomains from setting it; SameSite=Lax lets it ride Keycloak's redirect back.
    static final String BROWSER_COOKIE = "__Host-place_eskylab";

    private static final Duration BROWSER_COOKIE_LIFETIME = Duration.ofMinutes(10);
    private static final Pattern BROWSER_VALUE = Pattern.compile("[A-Za-z0-9_-]{22}==");

    private final EskylabLoginService eskylabLoginService;

    private final PlaceSessions placeSessions;

    private final ClientIp clientIp;

    private final AllowedOrigins allowedOrigins;

    @GetMapping("/login")
    public ResponseEntity<Result> login(@RequestParam(required = false) String prompt,
                                        @RequestParam(required = false) String returnTo,
                                        @CookieValue(name = BROWSER_COOKIE, required = false) String browser,
                                        HttpServletResponse response) {
        if (!eskylabLoginService.isConfigured()) {
            return notConfigured();
        }

        // Tabs logging in at the same time share the value, so none of them spoils another's login.
        String browserValue = browser != null && BROWSER_VALUE.matcher(browser).matches() ? browser : RandomTokens.generate();
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(BROWSER_COOKIE, browserValue)
                .path("/")
                .maxAge(BROWSER_COOKIE_LIFETIME)
                .httpOnly(true)
                .secure(true)
                .sameSite("Lax")
                .build().toString());

        return redirect(eskylabLoginService.start(returnTo, "none".equals(prompt), browserValue));
    }

    // Keycloak's tokens stay in the backend: the browser gets Place's session cookie and a redirect.
    @GetMapping("/callback")
    public ResponseEntity<Result> callback(@RequestParam(required = false) String state,
                                           @RequestParam(required = false) String code,
                                           @RequestParam(required = false) String error,
                                           @CookieValue(name = BROWSER_COOKIE, required = false) String browser,
                                           HttpServletRequest request,
                                           HttpServletResponse response) {
        if (!eskylabLoginService.isConfigured()) {
            return notConfigured();
        }

        var result = eskylabLoginService.finish(state, code, error, browser, clientIp.of(request));
        if (result.user() != null) {
            placeSessions.openEskylabSession(result.user(), result.role(), result.idTokenHint(), response);
        }
        return redirect(result.redirect());
    }

    /**
     * The logout as a form POST from the frontend (a top-level navigation, not a fetch). Only from
     * an allowed origin (PLACE_CORS_ALLOWED_ORIGINS; no Origin header counts as another site):
     * otherwise 403 and nothing changes. The Place session ends here (as at /api/users/logout),
     * and a session opened with e-skylab goes on to Keycloak's end-session endpoint (RP-initiated
     * logout, with the login's ID token as id_token_hint), so the e-skylab session ends as well
     * and the next visit does not log the person in again without asking. Keycloak then sends
     * the browser to the frontend; any other session goes there directly, and so does every
     * session while the e-skylab login is not configured. Only without PLACE_FRONTEND_URL is
     * there nowhere to go: 503.
     */
    @PostMapping("/logout")
    public ResponseEntity<Result> logout(@RequestParam(required = false) String returnTo,
                                         HttpServletRequest request,
                                         HttpServletResponse response) {
        if (!allowedOrigins.sentFrom(request)) {
            return Answers.of(new ErrorResult(Messages.otherOrigin, ErrorCodes.OTHER_ORIGIN));
        }
        UserToken session = placeSessions.session(request);
        boolean eskylabSession = session != null && session.getSource() == SessionSource.ESKYLAB;
        String idTokenHint = eskylabSession ? session.getIdTokenHint() : null;
        placeSessions.end(request, response);
        if (!eskylabLoginService.hasFrontend()) {
            return notConfigured();
        }
        return redirect(eskylabLoginService.logout(returnTo, eskylabSession, idTokenHint));
    }

    private static ResponseEntity<Result> redirect(URI location) {
        return ResponseEntity.status(HttpStatus.FOUND).location(location).build();
    }

    private static ResponseEntity<Result> notConfigured() {
        return Answers.of(new ErrorResult(Messages.eskylabLoginNotConfigured, ErrorCodes.ESKYLAB_LOGIN_NOT_CONFIGURED));
    }
}
