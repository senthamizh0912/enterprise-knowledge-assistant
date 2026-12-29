package com.example.knowledge_assistant.config;

import com.example.knowledge_assistant.security.JwtAuthenticationFilter;
import com.example.knowledge_assistant.security.JwtService;
import com.example.knowledge_assistant.security.RateLimitFilter;
import com.example.knowledge_assistant.security.RestAccessDeniedHandler;
import com.example.knowledge_assistant.security.RestAuthenticationEntryPoint;
import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    // We log in with JWT only. Declaring this bean stops Spring Boot from creating its default
    // in-memory user and printing a random password at every startup.
    @Bean
    public UserDetailsService userDetailsService() {
        return username -> {
            throw new UsernameNotFoundException("Password login through Spring Security is not used");
        };
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
                                                   JwtService jwtService,
                                                   RestAuthenticationEntryPoint entryPoint,
                                                   RestAccessDeniedHandler accessDeniedHandler)
            throws Exception {
        http
                // Lets a page hosted elsewhere (Vercel) call the API. Allowed addresses: see CorsConfig.
                .cors(Customizer.withDefaults())
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .authorizeHttpRequests(auth -> auth
                        // Streaming finishes with an internal "async dispatch" that carries no token.
                        // It only happens for a request that already passed authentication.
                        .dispatcherTypeMatchers(DispatcherType.ASYNC).permitAll()
                        // The web page itself must load before anyone has a token.
                        // Only these exact files are public. Every API call still needs a login.
                        .requestMatchers("/", "/index.html", "/styles.css", "/app.js",
                                "/config.js", "/intro.js", "/favicon.ico").permitAll()
                        // Logo, favicon and the opening animation
                        .requestMatchers("/assets/**").permitAll()
                        .requestMatchers("/api/v1/auth/register", "/api/v1/auth/login",
                                "/api/v1/auth/google").permitAll()
                        .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                        .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                        .requestMatchers("/error").permitAll()
                        // Everything else needs a valid token
                        .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                        .anyRequest().authenticated())
                .addFilterBefore(new JwtAuthenticationFilter(jwtService),
                        UsernamePasswordAuthenticationFilter.class)
                // After the JWT filter, so the limiter already knows who the user is
                .addFilterAfter(new RateLimitFilter(), JwtAuthenticationFilter.class);
        return http.build();
    }
}