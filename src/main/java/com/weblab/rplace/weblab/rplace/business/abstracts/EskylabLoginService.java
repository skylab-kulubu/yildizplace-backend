package com.weblab.rplace.weblab.rplace.business.abstracts;

import com.weblab.rplace.weblab.rplace.entities.dtos.EskylabLoginResult;

import java.net.URI;

/**
 * Logging in with e-skylab (ADR 0060). Open in every login mode: admins and
 * moderators always log in this way.
 */
public interface EskylabLoginService {

    /** False until every setting the login needs is there; the endpoints then say so. */
    boolean isConfigured();

    /**
     * Starts a login for the browser holding the given cookie value and returns where
     * that browser goes next: Keycloak's authorization endpoint, or the frontend with
     * ?sso=error when Keycloak cannot be reached.
     */
    URI start(String returnPath, boolean silent, String browser);

    /**
     * Finishes the login Keycloak sent the browser back from. Logged in: the user,
     * and the return path on the frontend. With prompt=none and no e-skylab session:
     * no user, and the frontend with ?sso=none. Anything else: no user, and the
     * frontend with ?sso=error; the reason goes to the log. A banned user, or a user
     * without a Place role at a banned address: no user, and the frontend with ?sso=banned.
     * An ID token without a school address (no school_email, or one outside the school
     * domain): no user, and the frontend with ?sso=no_school_email.
     */
    EskylabLoginResult finish(String state, String code, String error, String browser, String clientIp);

    /** Whether PLACE_FRONTEND_URL is set, so a browser can be sent to the frontend. */
    boolean hasFrontend();

    /**
     * Where the browser goes after its Place session ended, given how that session
     * was opened: for an e-skylab session Keycloak's end-session endpoint (with the
     * session's ID token as id_token_hint, when it has one), which ends the e-skylab
     * session too and then sends the browser to the frontend; for any other session,
     * when the e-skylab login is not configured or Keycloak cannot be reached, the
     * frontend directly. The return path is checked as the login checks it. Needs
     * the frontend (hasFrontend).
     */
    URI logout(String returnPath, boolean eskylabSession, String idTokenHint);
}
