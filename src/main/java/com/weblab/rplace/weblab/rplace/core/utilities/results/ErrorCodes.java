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

    private ErrorCodes() {
    }
}
