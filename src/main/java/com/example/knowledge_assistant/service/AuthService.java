package com.example.knowledge_assistant.service;

import com.example.knowledge_assistant.dto.LoginRequest;
import com.example.knowledge_assistant.dto.LoginResponse;
import com.example.knowledge_assistant.dto.RegisterRequest;
import com.example.knowledge_assistant.dto.UserResponse;
import com.example.knowledge_assistant.exception.ConflictException;
import com.example.knowledge_assistant.exception.UnauthorizedException;
import com.example.knowledge_assistant.model.Role;
import com.example.knowledge_assistant.model.User;
import com.example.knowledge_assistant.repository.UserRepository;
import com.example.knowledge_assistant.security.JwtService;
import com.example.knowledge_assistant.security.LoginAttemptService;
import jakarta.annotation.PostConstruct;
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
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final LoginAttemptService loginAttempts;

    // A real BCrypt hash of a random value. It is only used to spend the same time
    // on unknown emails as on real ones. Not final, so it is not a constructor argument.
    private String dummyHash;

    @PostConstruct
    void init() {
        dummyHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    @Transactional
    public UserResponse register(RegisterRequest request) {
        // Normalise so "A@x.com" and "a@x.com" are the same account
        String email = request.email().trim().toLowerCase(Locale.ROOT);

        if (userRepository.existsByEmail(email)) {
            throw new ConflictException("Email is already registered");
        }

        User user = new User();
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setFullName(request.fullName() == null || request.fullName().isBlank()
                ? null : request.fullName().trim());
        user.setRole(Role.USER); // never taken from the client

        User saved = userRepository.save(user);
        log.info("User registered: id={}", saved.getId());
        return UserResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public LoginResponse login(LoginRequest request) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);

        loginAttempts.recordAttempt(email);

        User user = userRepository.findByEmail(email).orElse(null);

        // Always run exactly one BCrypt comparison. Otherwise an unknown email answers instantly
        // while a real one takes ~100 ms, and that time difference reveals which emails exist.
        String hashToCheck = user == null ? dummyHash : user.getPasswordHash();
        boolean passwordMatches = passwordEncoder.matches(request.password(), hashToCheck);

        if (user == null || !passwordMatches) {
            log.warn("Failed login attempt for email={}", email);
            // Same message for "no such user" and "wrong password"
            throw new UnauthorizedException("Invalid email or password");
        }

        loginAttempts.loginSucceeded(email);
        log.info("User logged in: id={}", user.getId());
        return LoginResponse.bearer(jwtService.generateToken(user), jwtService.getExpirationSeconds());
    }
}