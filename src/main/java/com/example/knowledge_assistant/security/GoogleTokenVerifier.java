package com.example.knowledge_assistant.security;

import com.example.knowledge_assistant.exception.UnauthorizedException;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class GoogleTokenVerifier {

    private static final List<String> ISSUERS = List.of("accounts.google.com", "https://accounts.google.com");

    private final NimbusJwtDecoder decoder;

    public GoogleTokenVerifier(@Value("${app.google.client-id}") String clientId) {
        // Google's public keys prove the token really came from Google
        decoder = NimbusJwtDecoder.withJwkSetUri("https://www.googleapis.com/oauth2/v3/certs").build();

        OAuth2TokenValidator<Jwt> forThisApp = jwt ->
                ISSUERS.contains(jwt.getClaimAsString("iss"))
                        && jwt.getAudience() != null
                        && jwt.getAudience().contains(clientId) // a token made for another app is refused
                        ? OAuth2TokenValidatorResult.success()
                        : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"));

        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(new JwtTimestampValidator(), forThisApp));
    }

    public GoogleUser verify(String credential) {
        try {
            Jwt jwt = decoder.decode(credential);
            String email = jwt.getClaimAsString("email");
            if (email == null || !Boolean.TRUE.equals(jwt.getClaimAsBoolean("email_verified"))) {
                throw new UnauthorizedException("Google has not verified this email address");
            }
            return new GoogleUser(jwt.getSubject(), email, jwt.getClaimAsString("name"));
        } catch (JwtException e) {
            log.warn("Rejected Google token: {}", e.getMessage());
            throw new UnauthorizedException("Google sign-in could not be verified");
        }
    }
}
