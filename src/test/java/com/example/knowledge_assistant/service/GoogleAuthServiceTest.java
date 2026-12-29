package com.example.knowledge_assistant.service;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.knowledge_assistant.exception.ConflictException;
import com.example.knowledge_assistant.model.User;
import com.example.knowledge_assistant.repository.UserRepository;
import com.example.knowledge_assistant.security.GoogleTokenVerifier;
import com.example.knowledge_assistant.security.GoogleUser;
import com.example.knowledge_assistant.security.JwtService;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

class GoogleAuthServiceTest {

    private final GoogleTokenVerifier verifier = mock(GoogleTokenVerifier.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final GoogleAuthService service = new GoogleAuthService(
            verifier, userRepository, mock(PasswordEncoder.class), mock(JwtService.class));

    @Test
    void googleLoginDoesNotTakeOverAPasswordAccount() {
        when(verifier.verify("token")).thenReturn(new GoogleUser("sub-1", "A@example.com", "A"));
        when(userRepository.findByGoogleSubject("sub-1")).thenReturn(Optional.empty());
        when(userRepository.existsByEmail("a@example.com")).thenReturn(true);

        assertThrows(ConflictException.class, () -> service.login("token"));

        verify(userRepository, never()).save(any(User.class));
    }
}
