package com.weblab.rplace.weblab.rplace.entities.dtos;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Getter;

import java.time.Instant;

/**
 * GET /api/auth/session: whether this browser is logged in to Place, and how. The frontend reads it
 * to choose its screens (moderation for moderator and admin; canvas-wide tools for admin only) and
 * to show who is logged in. Without a session: {"loggedIn":false}.
 */
@Getter
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class SessionDto {

    private boolean loggedIn;

    /** The school address of the account. */
    private String schoolMail;

    /** How the session was opened: mail or eskylab. */
    private String source;

    /** user, moderator or admin (from place:moderator / place:admin at an e-skylab login). */
    private String role;

    /** When an elevated session ends (PLACE_ELEVATED_SESSION_TTL); none for the others. */
    private Instant endsAt;

    public static SessionDto loggedOut() {
        return new SessionDto(false, null, null, null, null);
    }
}
