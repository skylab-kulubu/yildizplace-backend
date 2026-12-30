package com.weblab.rplace.weblab.rplace.core.utilities.results;

/**
 * The code field of a refused request (Result.getCode), for the frontend to choose what to show.
 * The same words as the ?sso= flags of the e-skylab login where they mean the same thing. A code
 * never changes once a frontend reads it; new ones may be added.
 */
public final class ErrorCodes {

    /** The address is not a school address (@std.yildiz.edu.tr). */
    public static final String INVALID_SCHOOL_MAIL = "invalid_school_mail";

    /** The person or the address the request came from is banned. */
    public static final String BANNED = "banned";

    /** Too many login links in the last hour, for this address or from this network. */
    public static final String RATE_LIMITED = "rate_limited";

    /** The login link could not be mailed (SMTP); asking again later may work. */
    public static final String MAIL_NOT_SENT = "mail_not_sent";

    /** The mail login is closed in this mode (PLACE_LOGIN_MODE=eskylab); log in with e-skylab. */
    public static final String MAIL_LOGIN_CLOSED = "mail_login_closed";

    /** The mailed link is unknown, expired, or already used (single-use links); ask for a new one. */
    public static final String LOGIN_LINK_INVALID = "login_link_invalid";

    /** The elevated session reached its end (401); log in again (a silent e-skylab login will do). */
    public static final String SESSION_ENDED = "session_ended";

    /** The session the request came with is gone (401); log in again. */
    public static final String SESSION_NOT_FOUND = "session_not_found";

    /** The account's address is not a school address, so it may not place pixels. */
    public static final String SCHOOL_MAIL_REQUIRED = "school_mail_required";

    /** The person's last pixel is less than 3 seconds old; wait and send it again. */
    public static final String PIXEL_COOLDOWN = "pixel_cooldown";

    /** The colour is not in the palette. */
    public static final String COLOR_INVALID = "color_invalid";

    /** The cell is outside the canvas. */
    public static final String PIXEL_OUTSIDE_CANVAS = "pixel_outside_canvas";

    /** The packed cell number of a protected pixel does not open: too old, or not made by the frontend. */
    public static final String PIXEL_REQUEST_INVALID = "pixel_request_invalid";

    /** Nobody has painted this cell yet. */
    public static final String PIXEL_NOT_FOUND = "pixel_not_found";

    /** An answer, not a refusal (200): no pixel was placed in this time range. */
    public static final String NO_PIXELS_FOUND = "no_pixels_found";

    /** The area's start is after its end. */
    public static final String FILL_AREA_INVALID = "fill_area_invalid";

    /** In the final picture mode, this cell has no final colour. */
    public static final String FINAL_PIXEL_NOT_FOUND = "final_pixel_not_found";

    /** The uploaded final picture has a bad cell (the message says which); nothing changed. */
    public static final String FINAL_PIXELS_INVALID = "final_pixels_invalid";

    /** Turnstile did not accept the answer; solve a new one. */
    public static final String TURNSTILE_FAILED = "turnstile_failed";

    /** The 90 seconds a Turnstile answer opens for placing pixels are over; extend the session again. */
    public static final String TURNSTILE_EXPIRED = "turnstile_expired";

    /** The Turnstile answer is not the one this session was extended with; extend it again. */
    public static final String TURNSTILE_MISMATCH = "turnstile_mismatch";

    /** No account with this address. */
    public static final String USER_NOT_FOUND = "user_not_found";

    /** No login link or session with this value. */
    public static final String TOKEN_NOT_FOUND = "token_not_found";

    /** A moderator cannot ban themselves. */
    public static final String CANNOT_BAN_SELF = "cannot_ban_self";

    /** Only an admin can ban someone who is logged in as an admin. */
    public static final String CANNOT_BAN_ADMIN = "cannot_ban_admin";

    /** The person is banned already. */
    public static final String USER_ALREADY_BANNED = "user_already_banned";

    /** The address is banned already. */
    public static final String IP_ALREADY_BANNED = "ip_already_banned";

    /** The person is not banned: nothing to lift (404), or the answer to isUserBanned (200). */
    public static final String USER_NOT_BANNED = "user_not_banned";

    /** The address is not banned: nothing to lift (404), or the answer to isIpBanned (200). */
    public static final String IP_NOT_BANNED = "ip_not_banned";

    /** No whitelist entry with this id. */
    public static final String WHITELIST_ENTRY_NOT_FOUND = "whitelist_entry_not_found";

    /** Another entry with the same address counts already, so this one cannot be restored. */
    public static final String WHITELIST_RESTORE_CONFLICT = "whitelist_restore_conflict";

    /** The list filter is not current, revoked or all. */
    public static final String WHITELIST_LIFECYCLE_INVALID = "whitelist_lifecycle_invalid";

    /** Sent from another site than Place's own frontend. */
    public static final String OTHER_ORIGIN = "other_origin";

    /** The e-skylab login has no settings on this server. */
    public static final String ESKYLAB_LOGIN_NOT_CONFIGURED = "eskylab_login_not_configured";

    // Requests refused before they reach a service (ApiErrors).

    /** The body could not be read: not JSON, or a value of the wrong type. */
    public static final String REQUEST_MALFORMED = "request_malformed";

    /** A required parameter is missing; param names it. */
    public static final String PARAM_MISSING = "param_missing";

    /** A parameter has the wrong type; param names it. */
    public static final String PARAM_INVALID = "param_invalid";

    /** No such endpoint. */
    public static final String NOT_FOUND = "not_found";

    /** The endpoint does not take this HTTP method. */
    public static final String METHOD_NOT_ALLOWED = "method_not_allowed";

    /** The request cannot be answered as it was sent, for a reason without a code of its own. */
    public static final String REQUEST_INVALID = "request_invalid";

    /** Something went wrong in Place; the log has it. */
    public static final String INTERNAL_ERROR = "internal_error";

    private ErrorCodes() {
    }
}
