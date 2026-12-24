package com.example.knowledge_assistant.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.knowledge_assistant.dto.LoginRequest;
import com.example.knowledge_assistant.exception.UnauthorizedException;
import com.example.knowledge_assistant.model.User;
import com.example.knowledge_assistant.repository.UserRepository;
import com.example.knowledge_assistant.security.JwtService;
import com.example.knowledge_assistant.security.LoginAttemptService;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

class AuthServiceTest {

    private final UserRepository userRepository = mock(UserRepository.class);
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
    private final JwtService jwtService = mock(JwtService.class);
    private final AuthService service = new AuthService(
            userRepository, passwordEncoder, jwtService, new LoginAttemptService());

    @Test
    void unknownEmailStillRunsAPasswordCheckSoTimingDoesNotRevealIt() {
        when(passwordEncoder.encode(anyString())).thenReturn("dummy-hash");
        service.init();
        when(userRepository.findByEmail("nobody@example.com")).thenReturn(Optional.empty());

        assertThrows(UnauthorizedException.class,
                () -> service.login(new LoginRequest("nobody@example.com", "SomePassword1")));

        verify(passwordEncoder).matches("SomePassword1", "dummy-hash");
    }

    @Test
    void wrongPasswordGivesTheSameErrorAsAnUnknownEmail() {
        User user = new User();
        user.setEmail("a@example.com");
        user.setPasswordHash("real-hash");
        when(userRepository.findByEmail("a@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("wrong", "real-hash")).thenReturn(false);

        UnauthorizedException error = assertThrows(UnauthorizedException.class,
                () -> service.login(new LoginRequest("a@example.com", "wrong")));

        assertEquals("Invalid email or password", error.getMessage());
    }
}