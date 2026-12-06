package com.weblab.rplace.weblab.rplace.core.security;

import com.weblab.rplace.weblab.rplace.business.abstracts.BanService;
import com.weblab.rplace.weblab.rplace.business.abstracts.UserService;
import com.weblab.rplace.weblab.rplace.business.abstracts.UserTokenService;
import com.weblab.rplace.weblab.rplace.business.constants.Messages;
import com.weblab.rplace.weblab.rplace.core.utilities.results.ErrorCodes;
import com.weblab.rplace.weblab.rplace.core.utilities.results.ErrorResult;
import com.weblab.rplace.weblab.rplace.entities.UserToken;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;

/**
 * Logs a request in with its user_token cookie. What the request may do comes from
 * the session alone (ADR 0060): ROLE_USER, plus ROLE_ADMIN or ROLE_MODERATOR on an
 * elevated e-skylab session. The user's rows in the authorities table grant nothing.
 * An elevated session past its end is deleted and the request is refused with 401.
 *
 * <p>Bans hold on every request (ticket 08): the session of a banned user is ended
 * (row and cookies) and the request goes on without it; a session used from a
 * banned address is left out of this request but kept. Endpoints that need a
 * session then answer 403 with the reason (BannedRequestEntryPoint); public ones
 * still answer. An address ban does not hold for an elevated session, so a
 * moderator on a banned shared network can still lift the ban.
 *
 * <p>A live session on the old API host gets its cookies on the new Domain
 * (PlaceSessions.moveFromLegacyDomain, ADR 0090).
 */
@Component
public class TokenAuthFilter extends OncePerRequestFilter {

    /** The e-skylab logout (EskylabLoginController), which ends the request's session itself. */
    public static final RequestMatcher ESKYLAB_LOGOUT = PathPatternRequestMatcher.withDefaults()
            .matcher(HttpMethod.POST, "/api/auth/eskylab/logout");

    private final UserTokenService userTokenService;

    private final UserService userService;

    private final PlaceSessions placeSessions;

    private final Clock clock;

    private final ObjectMapper objectMapper;

    private final BanService banService;

    private final ClientIp clientIp;

    // The services stay lazy as before; a Clock cannot be proxied, so it is not.
    @Autowired
    public TokenAuthFilter(@Lazy UserTokenService userTokenService, @Lazy UserService userService, @Lazy PlaceSessions placeSessions,
                           Clock clock, ObjectMapper objectMapper, @Lazy BanService banService, ClientIp clientIp) {
        this.userTokenService = userTokenService;
        this.userService = userService;
        this.placeSessions = placeSessions;
        this.clock = clock;
        this.objectMapper = objectMapper;
        this.banService = banService;
        this.clientIp = clientIp;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {
        String token = PlaceSessions.sessionToken(request);
        // The e-skylab logout needs no login: it ends the session itself, whatever state it is in
        // (ended, banned user), and sends the browser on to Keycloak.
        UserToken session = token == null || ESKYLAB_LOGOUT.matches(request)
                ? null : userTokenService.findSession(token);

        if (session != null && session.hasEndedBy(clock.instant())) {
            // Ended, not kept on as a user session: the next login reads the person's roles afresh.
            placeSessions.end(request, response);
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            objectMapper.writeValue(response.getWriter(), new ErrorResult(Messages.sessionEnded, ErrorCodes.SESSION_ENDED));
            return;
        }

        if (session != null && SecurityContextHolder.getContext().getAuthentication() == null) {
            var user = userService.getUserById(session.getUserId());
            if (user.isSuccess() && banService.isUserIdBanned(user.getData().getId())) {
                placeSessions.end(request, response);
                request.setAttribute(BannedRequestEntryPoint.BAN_MESSAGE, Messages.userIsBanned);
            } else if (user.isSuccess() && session.getRole() == null && banService.isIpAddressBanned(clientIp.of(request))) {
                request.setAttribute(BannedRequestEntryPoint.BAN_MESSAGE, Messages.ipBanned);
                placeSessions.moveFromLegacyDomain(request, token, session, response);
            } else if (user.isSuccess()) {
                var authToken = new UsernamePasswordAuthenticationToken(user.getData(), token, session.grantedRoles());
                authToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                SecurityContextHolder.getContext().setAuthentication(authToken);
                placeSessions.moveFromLegacyDomain(request, token, session, response);
            }
        }

        filterChain.doFilter(request, response);
    }

}
