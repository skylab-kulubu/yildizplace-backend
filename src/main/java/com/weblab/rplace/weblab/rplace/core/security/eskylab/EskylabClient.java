package com.weblab.rplace.weblab.rplace.core.security.eskylab;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.BadJOSEException;
import com.nimbusds.jose.proc.JWSVerificationKeySelector;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.util.DefaultResourceRetriever;
import com.nimbusds.jwt.JWT;
import com.nimbusds.jwt.JWTParser;
import com.nimbusds.oauth2.sdk.AuthorizationCode;
import com.nimbusds.oauth2.sdk.AuthorizationCodeGrant;
import com.nimbusds.oauth2.sdk.AuthorizationGrant;
import com.nimbusds.oauth2.sdk.ClientCredentialsGrant;
import com.nimbusds.oauth2.sdk.GeneralException;
import com.nimbusds.oauth2.sdk.ParseException;
import com.nimbusds.oauth2.sdk.ResponseType;
import com.nimbusds.oauth2.sdk.Scope;
import com.nimbusds.oauth2.sdk.TokenRequest;
import com.nimbusds.oauth2.sdk.TokenResponse;
import com.nimbusds.oauth2.sdk.auth.ClientSecretBasic;
import com.nimbusds.oauth2.sdk.auth.Secret;
import com.nimbusds.oauth2.sdk.http.HTTPRequest;
import com.nimbusds.oauth2.sdk.id.ClientID;
import com.nimbusds.oauth2.sdk.id.Issuer;
import com.nimbusds.oauth2.sdk.id.State;
import com.nimbusds.oauth2.sdk.pkce.CodeChallengeMethod;
import com.nimbusds.oauth2.sdk.pkce.CodeVerifier;
import com.nimbusds.oauth2.sdk.token.AccessToken;
import com.nimbusds.openid.connect.sdk.AuthenticationRequest;
import com.nimbusds.openid.connect.sdk.LogoutRequest;
import com.nimbusds.openid.connect.sdk.Nonce;
import com.nimbusds.openid.connect.sdk.OIDCScopeValue;
import com.nimbusds.openid.connect.sdk.OIDCTokenResponse;
import com.nimbusds.openid.connect.sdk.OIDCTokenResponseParser;
import com.nimbusds.openid.connect.sdk.Prompt;
import com.nimbusds.openid.connect.sdk.claims.IDTokenClaimsSet;
import com.nimbusds.openid.connect.sdk.op.OIDCProviderMetadata;
import com.nimbusds.openid.connect.sdk.validators.IDTokenValidator;
import com.weblab.rplace.weblab.rplace.core.observability.TraceHeaders;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Place's side of e-skylab's Keycloak (ADR 0060): the backend is the confidential
 * client "place" and runs the authorization code flow with PKCE. Keycloak's
 * endpoints come from its discovery document, read once and kept; its signing keys
 * are cached and read again when an unknown key shows up. The code is redeemed here
 * and the ID token is checked here; its checked claims go out, and the ID token
 * itself only to be kept as the session's logout hint. A person's access and refresh
 * tokens never leave this class; serviceToken gives out Place's own.
 */
@Component
public class EskylabClient {

    private static final int TIMEOUT_MILLIS = 5000;

    // Keycloak signs with one of these; symmetric and unsigned tokens are never accepted.
    private static final Set<JWSAlgorithm> SIGNING_ALGORITHMS = Set.of(
            JWSAlgorithm.RS256, JWSAlgorithm.RS384, JWSAlgorithm.RS512,
            JWSAlgorithm.PS256, JWSAlgorithm.PS384, JWSAlgorithm.PS512,
            JWSAlgorithm.ES256, JWSAlgorithm.ES384, JWSAlgorithm.ES512);

    private final String issuer;
    private final String clientId;
    private final String clientSecret;
    private final String redirectUri;

    private final TraceHeaders traceHeaders;

    // Keycloak's endpoints and the ID token checks built on them, once discovery worked.
    private volatile Discovered discovered;

    private record Discovered(OIDCProviderMetadata metadata, IDTokenValidator idTokenValidator) {
    }

    /** A redeemed login: the checked claims of the ID token, and the ID token as Keycloak signed it. */
    public record SignedIn(IDTokenClaimsSet claims, String idToken) {
    }

    public EskylabClient(@Value("${keycloak.issuer:}") String issuer,
                         @Value("${keycloak.client-id:}") String clientId,
                         @Value("${keycloak.client-secret:}") String clientSecret,
                         @Value("${keycloak.redirect-uri:}") String redirectUri,
                         TraceHeaders traceHeaders) {
        this.issuer = issuer.trim();
        this.clientId = clientId.trim();
        this.clientSecret = clientSecret;
        this.redirectUri = redirectUri.trim();
        this.traceHeaders = traceHeaders;
    }

    /** The environment variables the e-skylab login still needs; empty when it is configured. */
    public List<String> missingSettings() {
        List<String> missing = new ArrayList<>();
        if (issuer.isEmpty()) {
            missing.add("KEYCLOAK_ISSUER");
        }
        if (clientId.isEmpty()) {
            missing.add("KEYCLOAK_CLIENT_ID");
        }
        if (clientSecret.isBlank()) {
            missing.add("KEYCLOAK_CLIENT_SECRET");
        }
        if (redirectUri.isEmpty()) {
            missing.add("KEYCLOAK_REDIRECT_URI");
        }
        return missing;
    }

    /** Keycloak's authorization endpoint with this login's state, nonce and PKCE challenge. */
    public URI authorizationRequest(State state, Nonce nonce, CodeVerifier codeVerifier, boolean silent) throws EskylabLoginException {
        var request = new AuthenticationRequest.Builder(
                new ResponseType(ResponseType.Value.CODE),
                new Scope(OIDCScopeValue.OPENID),
                new ClientID(clientId),
                URI.create(redirectUri))
                .endpointURI(discover().metadata().getAuthorizationEndpointURI())
                .state(state)
                .nonce(nonce)
                .codeChallenge(codeVerifier, CodeChallengeMethod.S256);
        if (silent) {
            request.prompt(new Prompt(Prompt.Type.NONE));
        }
        return request.build().toURI();
    }

    /**
     * Keycloak's end-session endpoint for an RP-initiated logout (OpenID Connect
     * RP-Initiated Logout 1.0): id_token_hint (the ID token of the session's login)
     * names the e-skylab session, so Keycloak ends it without asking; client_id names
     * this client, post_logout_redirect_uri where Keycloak sends the browser afterwards.
     * Without a hint (sessions from before it was kept) Keycloak asks the person to
     * confirm. The address must be one of the client's valid post logout redirect URIs.
     */
    public URI logoutRequest(String idTokenHint, URI postLogoutRedirect) throws EskylabLoginException {
        URI endSession = discover().metadata().getEndSessionEndpointURI();
        if (endSession == null) {
            throw new EskylabLoginException("Keycloak's discovery document has no end_session_endpoint");
        }
        JWT hint = null;
        if (idTokenHint != null && !idTokenHint.isBlank()) {
            try {
                hint = JWTParser.parse(idTokenHint);
            } catch (java.text.ParseException e) {
                // Not a token: log out without the hint; Keycloak then asks.
            }
        }
        return new LogoutRequest(endSession, hint, null, new ClientID(clientId), postLogoutRedirect, null, null).toURI();
    }

    /**
     * Redeems the code with the client secret and the PKCE verifier and returns the
     * checked claims of the ID token (signature with Keycloak's keys, issuer, audience
     * containing this client, nonce, expiry and issue time) with the ID token itself.
     */
    public SignedIn redeem(String code, CodeVerifier codeVerifier, Nonce nonce) throws EskylabLoginException {
        Discovered keycloak = discover();

        TokenResponse response = requestTokens(keycloak, clientId, clientSecret,
                new AuthorizationCodeGrant(new AuthorizationCode(code), URI.create(redirectUri), codeVerifier));

        JWT idToken = ((OIDCTokenResponse) response.toSuccessResponse()).getOIDCTokens().getIDToken();
        if (idToken == null) {
            throw new EskylabLoginException("token endpoint answer has no ID token");
        }
        try {
            return new SignedIn(keycloak.idTokenValidator().validate(idToken, nonce), idToken.serialize());
        } catch (BadJOSEException | JOSEException e) {
            throw new EskylabLoginException("ID token rejected: " + e.getMessage());
        }
    }

    /**
     * An access token of a service account (client credentials grant), with which Place
     * itself calls another e-skylab service. No person is behind it.
     */
    public AccessToken serviceToken(String serviceClientId, String serviceClientSecret) throws EskylabLoginException {
        return requestTokens(discover(), serviceClientId, serviceClientSecret, new ClientCredentialsGrant())
                .toSuccessResponse().getTokens().getAccessToken();
    }

    private TokenResponse requestTokens(Discovered keycloak, String id, String secret, AuthorizationGrant grant) throws EskylabLoginException {
        HTTPRequest request = new TokenRequest(
                keycloak.metadata().getTokenEndpointURI(),
                new ClientSecretBasic(new ClientID(id), new Secret(secret)),
                grant)
                .toHTTPRequest();
        request.setConnectTimeout(TIMEOUT_MILLIS);
        request.setReadTimeout(TIMEOUT_MILLIS);
        // Nimbus is not a Spring client: traceparent and X-Request-Id are added by hand.
        traceHeaders.current().forEach(request::setHeader);

        TokenResponse response;
        try {
            response = OIDCTokenResponseParser.parse(request.send());
        } catch (IOException e) {
            throw new EskylabLoginException("token endpoint unreachable: " + e.getClass().getSimpleName(), EskylabLoginException.LOGIN_PROVIDER_UNAVAILABLE);
        } catch (ParseException e) {
            // The parse error may quote the response, and the response holds the tokens.
            throw new EskylabLoginException("token endpoint answer could not be read");
        }
        if (!response.indicatesSuccess()) {
            var error = response.toErrorResponse().getErrorObject();
            throw new EskylabLoginException("token endpoint refused the " + grant.getType().getValue() + " grant: " + error.getCode() + " (HTTP " + error.getHTTPStatusCode() + ")",
                    error.getHTTPStatusCode() >= 500 ? EskylabLoginException.LOGIN_PROVIDER_UNAVAILABLE : EskylabLoginException.ERROR);
        }
        return response;
    }

    /**
     * The roles the person has on this client, as Keycloak puts them in the token:
     * resource_access.<client id>.roles. Roles of other clients and realm roles are not
     * read. Anything shaped otherwise counts as no roles.
     */
    public Set<String> clientRoles(IDTokenClaimsSet claims) {
        if (claims.getClaim("resource_access") instanceof Map<?, ?> clients
                && clients.get(clientId) instanceof Map<?, ?> client
                && client.get("roles") instanceof Collection<?> roles) {
            return roles.stream()
                    .filter(String.class::isInstance)
                    .map(String.class::cast)
                    .collect(Collectors.toUnmodifiableSet());
        }
        return Set.of();
    }

    private Discovered discover() throws EskylabLoginException {
        Discovered known = discovered;
        if (known == null) {
            // Without a lock: requests that come before it is known each read it, which is harmless.
            // Behind a lock they would wait out a silent Keycloak's time limit one after the other.
            known = fetchDiscovery();
            discovered = known;
        }
        return known;
    }

    private Discovered fetchDiscovery() throws EskylabLoginException {
        try {
            OIDCProviderMetadata metadata = OIDCProviderMetadata.resolve(new Issuer(issuer), TIMEOUT_MILLIS, TIMEOUT_MILLIS);
            JWKSource<SecurityContext> keys = JWKSourceBuilder
                    .create(metadata.getJWKSetURI().toURL(), new DefaultResourceRetriever(TIMEOUT_MILLIS, TIMEOUT_MILLIS))
                    .build();
            var validator = new IDTokenValidator(metadata.getIssuer(), new ClientID(clientId),
                    new JWSVerificationKeySelector<>(SIGNING_ALGORITHMS, keys), null);
            return new Discovered(metadata, validator);
        } catch (GeneralException | IOException e) {
            throw new EskylabLoginException("Keycloak discovery at " + issuer + " failed: " + e.getMessage(), EskylabLoginException.LOGIN_PROVIDER_UNAVAILABLE);
        }
    }
}
