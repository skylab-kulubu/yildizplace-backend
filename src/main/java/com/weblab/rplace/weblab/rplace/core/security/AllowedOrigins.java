package com.weblab.rplace.weblab.rplace.core.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The browser origins Place's own pages come from: PLACE_CORS_ALLOWED_ORIGINS, the list
 * CorsConfig allows. The CORS check lets a request without an Origin header through (it is
 * not a cross-origin request); an endpoint that must come from Place's page asks here, where
 * a missing Origin counts as another site. Browsers send Origin with every POST.
 */
@Component
public class AllowedOrigins {

    private final Set<String> origins;

    public AllowedOrigins(@Value("${place.cors.allowed-origins}") String[] origins) {
        this.origins = Arrays.stream(origins).map(String::trim).filter(o -> !o.isEmpty()).collect(Collectors.toUnmodifiableSet());
    }

    /** Whether the request's Origin header is one of the allowed origins. */
    public boolean sentFrom(HttpServletRequest request) {
        String origin = request.getHeader(HttpHeaders.ORIGIN);
        return origin != null && origins.contains(origin);
    }
}
