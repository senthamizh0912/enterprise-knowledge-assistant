package com.example.knowledge_assistant.security;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.example.knowledge_assistant.exception.TooManyLoginAttemptsException;
import org.junit.jupiter.api.Test;

class LoginAttemptServiceTest {

    private final LoginAttemptService service = new LoginAttemptService();

    private void useAllAttempts(String email) {
        for (int i = 0; i < LoginAttemptService.MAX_ATTEMPTS; i++) {
            service.recordAttempt(email);
        }
    }

    @Test
    void blocksOneAccountAfterTooManyAttempts() {
        useAllAttempts("a@example.com");

        assertThrows(TooManyLoginAttemptsException.class, () -> service.recordAttempt("a@example.com"));
        assertDoesNotThrow(() -> service.recordAttempt("b@example.com"));
    }

    @Test
    void successfulLoginResetsTheCount() {
        useAllAttempts("a@example.com");

        service.loginSucceeded("a@example.com");

        assertDoesNotThrow(() -> service.recordAttempt("a@example.com"));
    }
}
