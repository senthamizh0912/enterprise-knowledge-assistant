package com.example.knowledge_assistant.security;

import com.example.knowledge_assistant.exception.TooManyLoginAttemptsException;
import java.time.Clock;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Limits password guesses for one account. The IP based rate limiter can be dodged by sending a
 * made-up X-Forwarded-For header, but the email being attacked cannot be faked.
 * Kept in memory, so it resets when the app restarts.
 */
@Component
public class LoginAttemptService {

    public static final int MAX_ATTEMPTS = 5;
    static final long WINDOW_MILLIS = 15 * 60_000;

    private record Attempts(long startMillis, int count) {}

    private final Map<String, Attempts> attempts = new ConcurrentHashMap<>();
    private final Clock clock;

    @Autowired
    public LoginAttemptService() {
        this(Clock.systemUTC());
    }

    LoginAttemptService(Clock clock) {
        this.clock = clock;
    }

    /** Counts one attempt BEFORE the password is checked, so parallel guesses cannot slip through. */
    public void recordAttempt(String email) {
        long now = clock.millis();
        attempts.values().removeIf(a -> now - a.startMillis() >= WINDOW_MILLIS);

        // The count stops at MAX_ATTEMPTS + 1 and the start time never moves,
        // so someone hammering an account cannot keep it locked longer than one window
        Attempts current = attempts.compute(email, (key, old) -> old == null
                ? new Attempts(now, 1)
                : new Attempts(old.startMillis(), Math.min(old.count() + 1, MAX_ATTEMPTS + 1)));

        if (current.count() > MAX_ATTEMPTS) {
            long waitMillis = current.startMillis() + WINDOW_MILLIS - now;
            throw new TooManyLoginAttemptsException(Math.max(1, waitMillis / 1000));
        }
    }

    public void loginSucceeded(String email) {
        attempts.remove(email);
    }
}
