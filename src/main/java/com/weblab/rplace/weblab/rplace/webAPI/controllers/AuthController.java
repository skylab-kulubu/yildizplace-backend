package com.weblab.rplace.weblab.rplace.webAPI.controllers;

import com.weblab.rplace.weblab.rplace.core.security.LoginMode;
import com.weblab.rplace.weblab.rplace.core.security.PlaceSessions;
import com.weblab.rplace.weblab.rplace.entities.Role;
import com.weblab.rplace.weblab.rplace.entities.SessionSource;
import com.weblab.rplace.weblab.rplace.entities.User;
import com.weblab.rplace.weblab.rplace.entities.UserToken;
import com.weblab.rplace.weblab.rplace.entities.dtos.LoginModeDto;
import com.weblab.rplace.weblab.rplace.entities.dtos.SessionDto;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Locale;

@RestController
@RequestMapping("api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final LoginMode loginMode;

    private final PlaceSessions placeSessions;

    // Admins and moderators log in with e-skylab whatever the mode is (ADR 0060).
    @GetMapping("/mode")
    public LoginModeDto getMode() {
        return new LoginModeDto(loginMode.getValue(), LoginMode.ESKYLAB.getValue());
    }

    // The session TokenAuthFilter let in, if any. An elevated session past its end never gets here
    // (401 session_ended), and a banned person's session is left out (loggedIn false).
    @GetMapping("/session")
    public SessionDto getSession(HttpServletRequest request) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof User user)) {
            return SessionDto.loggedOut();
        }
        UserToken session = placeSessions.session(request);
        if (session == null) {
            return SessionDto.loggedOut();
        }
        // Sessions from before the source was recorded came from the mail login (SessionSource).
        SessionSource source = session.getSource() == null ? SessionSource.MAIL : session.getSource();
        return new SessionDto(true, user.getSchoolMail(), source.name().toLowerCase(Locale.ROOT),
                roleName(session.getRole()), session.getExpiresAt());
    }

    private static String roleName(Role role) {
        if (role == Role.ROLE_ADMIN) {
            return "admin";
        }
        if (role == Role.ROLE_MODERATOR) {
            return "moderator";
        }
        return "user";
    }
}
