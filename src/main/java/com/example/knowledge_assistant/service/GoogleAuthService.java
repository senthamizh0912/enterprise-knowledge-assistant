package com.example.knowledge_assistant.service;

import com.example.knowledge_assistant.dto.LoginResponse;
import com.example.knowledge_assistant.exception.ConflictException;
import com.example.knowledge_assistant.model.Role;
import com.example.knowledge_assistant.model.User;
import com.example.knowledge_assistant.repository.UserRepository;
import com.example.knowledge_assistant.security.GoogleTokenVerifier;
import com.example.knowledge_assistant.security.GoogleUser;
import com.example.knowledge_assistant.security.JwtService;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class GoogleAuthService {

    private final GoogleTokenVerifier verifier;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    @Transactional
    public LoginResponse login(String credential) {
        GoogleUser google = verifier.verify(credential);
        User user = userRepository.findByGoogleSubject(google.subject())
                .orElseGet(() -> createUser(google));
        log.info("User logged in with Google: id={}", user.getId());
        return LoginResponse.bearer(jwtService.generateToken(user), jwtService.getExpirationSeconds());
    }

    private User createUser(GoogleUser google) {
        String email = google.email().trim().toLowerCase(Locale.ROOT);

        // Password accounts have unverified emails, so we never join one to a Google login
        if (userRepository.existsByEmail(email)) {
            throw new ConflictException("This email already has a password account. Please sign in with your password.");
        }

        User user = new User();
        user.setEmail(email);
        user.setGoogleSubject(google.subject());
        // Nobody knows this password, so the account can only be opened through Google
        user.setPasswordHash(passwordEncoder.encode(UUID.randomUUID().toString()));
        user.setFullName(google.fullName());
        user.setRole(Role.USER);
        return userRepository.save(user);
    }
}
