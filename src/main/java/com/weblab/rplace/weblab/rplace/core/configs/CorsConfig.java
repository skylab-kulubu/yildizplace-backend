package com.weblab.rplace.weblab.rplace.core.configs;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

/**
 * Origins that may call /api/** from a browser with the login cookies. Production allows
 * the https frontend alone (place.cors.allowed-origins in application.properties); the
 * frontend's dev server (http://localhost:3000) is added only by the dev profile
 * (application-dev.properties). A request from any other origin gets 403 before the
 * endpoint runs, which is what stops a sibling subdomain (SecurityConfig). The canvas socket
 * (/rplace) allows the same origins (WebSocketConfig).
 *
 * <p>Spring Security applies it (SecurityConfig), before the login is looked at: a 401 or 403
 * carries the CORS headers too, without which the browser hides the answer from the frontend.
 */
@Configuration
public class CorsConfig {

    private static final List<String> HEADERS = List.of(
            "Access-Control-Allow-Headers",
            "Access-Control-Allow-Origin",
            "Access-Control-Request-Method",
            "Access-Control-Request-Headers",
            "Origin",
            "Cache-Control",
            "Content-Type",
            "Authorization");

    @Bean
    public CorsConfigurationSource corsConfigurationSource(@Value("${place.cors.allowed-origins}") List<String> allowedOrigins) {
        CorsConfiguration api = new CorsConfiguration();
        api.setAllowedOrigins(allowedOrigins);
        api.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE"));
        api.setAllowedHeaders(HEADERS);
        api.setExposedHeaders(HEADERS);
        api.setAllowCredentials(true);
        api.setMaxAge(1800L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", api);
        return source;
    }
}
