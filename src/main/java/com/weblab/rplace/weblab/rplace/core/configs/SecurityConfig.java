package com.weblab.rplace.weblab.rplace.core.configs;

import com.weblab.rplace.weblab.rplace.business.abstracts.UserService;
import com.weblab.rplace.weblab.rplace.core.security.BannedRequestEntryPoint;
import com.weblab.rplace.weblab.rplace.core.security.TokenAuthFilter;
import jakarta.servlet.DispatcherType;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;


@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig{

    private final TokenAuthFilter tokenAuthFilter;

    private final UserService userService;

    private final BannedRequestEntryPoint bannedRequestEntryPoint;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
       // No CSRF token: the login cookies are SameSite=Lax, so other sites cannot send them with a POST,
       // and the CORS check (CorsConfig) refuses a request from any other origin, a sibling subdomain
       // included, before the endpoint runs.
       return http
               .csrf(AbstractHttpConfigurer::disable)
               .authorizeHttpRequests(x ->
                       x
                               .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                               // Spring's error page; without it every 400/405/500 on a public endpoint shows as a bare 403.
                               .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()

                               .requestMatchers("/api/pixels/addPixel").hasAnyRole("ADMIN", "MODERATOR")
                               .requestMatchers("/api/pixels/getBoard").hasAnyRole("ADMIN", "MODERATOR")
                               .requestMatchers("/api/pixels/getColors").permitAll()
                               .requestMatchers("/api/pixels/getByXAndY").hasAnyRole("ADMIN", "MODERATOR")
                               .requestMatchers("/api/pixels/getPixelsBetweenDates").permitAll()
                               // Canvas-wide changes are the admin's (place:admin); moderators moderate people and pixels.
                               .requestMatchers("/api/pixels/fill").hasRole("ADMIN")
                               .requestMatchers("/api/pixels/bringBackPixels").hasRole("ADMIN")
                               .requestMatchers("/api/pixels/getUnixTime").permitAll()
                               .requestMatchers("/api/pixels/addProtectedPixel").hasAnyRole("ADMIN", "USER", "MODERATOR")

                               .requestMatchers("/api/pixelLogs/**").hasAnyRole("ADMIN", "MODERATOR")

<<<<<<< HEAD
                               .requestMatchers(HttpMethod.GET, "/api/finalPixels/summary").hasAnyRole("ADMIN", "MODERATOR")
                               .requestMatchers(HttpMethod.PUT, "/api/finalPixels").hasRole("ADMIN")

=======
>>>>>>> origin/main
                               .requestMatchers("/api/auth/mode", "/api/auth/session").permitAll()
                               .requestMatchers("/api/auth/eskylab/login", "/api/auth/eskylab/callback").permitAll()
                               .requestMatchers(TokenAuthFilter.ESKYLAB_LOGOUT).permitAll()

                               .requestMatchers("/api/users/register").permitAll()
                               .requestMatchers("/api/users/login").permitAll()
                               .requestMatchers("/api/users/logout").permitAll()

                               .requestMatchers("/api/userTokens/extendToken").hasAnyRole("USER", "ADMIN", "MODERATOR")
                               .requestMatchers("/api/userTokens/**").hasAnyRole("ADMIN", "MODERATOR")

                               .requestMatchers("/api/bans/**").hasAnyRole("ADMIN", "MODERATOR")

                               .requestMatchers("/api/whitelistedMails", "/api/whitelistedMails/**").hasAnyRole("ADMIN", "MODERATOR")

                               .requestMatchers("/rplace/**").permitAll()

                               .requestMatchers(HttpMethod.GET, "/health").permitAll()
<<<<<<< HEAD
                               // The API description (OpenAPI 3, springdoc) for the platform's API documentation page.
                               .requestMatchers(HttpMethod.GET, "/v3/api-docs", "/v3/api-docs/**").permitAll()
=======
>>>>>>> origin/main
                               // Served on the management port only (MANAGEMENT_SERVER_PORT); the API port has no such path.
                               .requestMatchers(HttpMethod.GET, "/actuator/prometheus").permitAll()

                               .anyRequest().authenticated()

               )
               .sessionManagement(x -> x.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
               .exceptionHandling(x -> x.authenticationEntryPoint(bannedRequestEntryPoint))
               .authenticationProvider(authenticationProvider())
               .addFilterBefore(tokenAuthFilter, UsernamePasswordAuthenticationFilter.class)
               .build();

    }

    @Bean
    public AuthenticationProvider authenticationProvider() {
        DaoAuthenticationProvider authenticationProvider = new DaoAuthenticationProvider();
        authenticationProvider.setUserDetailsService(userService);
        return authenticationProvider;
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration configuration) throws Exception {
        return configuration.getAuthenticationManager();
    }
}
