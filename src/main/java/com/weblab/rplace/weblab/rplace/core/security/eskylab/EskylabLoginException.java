package com.weblab.rplace.weblab.rplace.core.security.eskylab;

/**
 * An e-skylab login that cannot go on. The message is for the log: it says what
 * went wrong and never carries a token, a code or the client secret.
 */
public class EskylabLoginException extends Exception {

    /** ?sso= on the frontend: no reason the person could act on. */
    public static final String ERROR = "error";

    /** ?sso= on the frontend: the login took more than 10 minutes or was finished already; start again. */
    public static final String LOGIN_EXPIRED = "login_expired";

    /** ?sso= on the frontend: the login was started in another browser. */
    public static final String LOGIN_OTHER_BROWSER = "login_other_browser";

    /** ?sso= on the frontend: Keycloak does not answer; try again later. */
    public static final String LOGIN_PROVIDER_UNAVAILABLE = "login_provider_unavailable";

    private final String ssoFlag;

    public EskylabLoginException(String message) {
        this(message, ERROR);
    }

    public EskylabLoginException(String message, String ssoFlag) {
        super(message);
        this.ssoFlag = ssoFlag;
    }

    /** What the frontend is told (?sso=), so that it can say what to do next. */
    public String getSsoFlag() {
        return ssoFlag;
    }
}
