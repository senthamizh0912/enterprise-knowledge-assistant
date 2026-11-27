package com.example.knowledge_assistant.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Simple fixed-window rate limiter kept in memory.
 * Good enough for one running copy of the app; use a shared store such as Redis for several.
 */
@Slf4j
public class RateLimitFilter extends OncePerRequestFilter {

    public static final int AUTH_LIMIT = 10;
    public static final int CHAT_LIMIT = 20;
    public static final int GENERAL_LIMIT = 120;
    private static final long WINDOW_MILLIS = 60_000;

    private enum Category { AUTH, CHAT, GENERAL }

    private record Window(long startMillis, int count) {}

    private final Map<String, Window> windows = new ConcurrentHashMap<>();
    private final AtomicLong lastCleanup = new AtomicLong(System.currentTimeMillis());

    // Health checks and API docs must never be blocked
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.startsWith("/actuator/")
                || path.startsWith("/swagger-ui")
                || path.startsWith("/v3/api-docs");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        Category category = categoryOf(request);
        String key = category + "|" + identityOf(request);
        long now = System.currentTimeMillis();

        cleanupIfDue(now);

        // compute() is atomic per key, so two requests at the same moment cannot miscount
        Window window = windows.compute(key, (k, existing) ->
                existing == null || now - existing.startMillis() >= WINDOW_MILLIS
                        ? new Window(now, 1)
                        : new Window(existing.startMillis(), existing.count() + 1));

        if (window.count() > limitOf(category)) {
            long retryAfter = Math.max(1, (window.startMillis() + WINDOW_MILLIS - now) / 1000 + 1);
            log.warn("Rate limit exceeded: key={}, path={}", key, request.getRequestURI());
            reject(response, retryAfter);
            return;
        }
        chain.doFilter(request, response);
    }

    private Category categoryOf(HttpServletRequest request) {
        String path = request.getRequestURI();
        if (path.startsWith("/api/v1/auth/")) {
            return Category.AUTH;
        }
        if (path.startsWith("/api/v1/chat") && "POST".equals(request.getMethod())) {
            return Category.CHAT;
        }
        return Category.GENERAL;
    }

    private int limitOf(Category category) {
        return switch (category) {
            case AUTH -> AUTH_LIMIT;
            case CHAT -> CHAT_LIMIT;
            case GENERAL -> GENERAL_LIMIT;
        };
    }

    // Logged-in users are counted by user id (so an office sharing one IP is not punished together).
    // Everyone else is counted by IP address.
    private String identityOf(HttpServletRequest request) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuthenticatedUser user) {
            return "user:" + user.id();
        }
        return "ip:" + request.getRemoteAddr();
    }

    // Removes expired counters about once a minute so the map cannot grow forever
    private void cleanupIfDue(long now) {
        long last = lastCleanup.get();
        if (now - last >= WINDOW_MILLIS && lastCleanup.compareAndSet(last, now)) {
            windows.entrySet().removeIf(e -> now - e.getValue().startMillis() >= WINDOW_MILLIS);
        }
    }

    private void reject(HttpServletResponse response, long retryAfterSeconds) throws IOException {
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Retry-After", String.valueOf(retryAfterSeconds));
        response.getWriter().write("{\"success\":false,\"message\":\"Too many requests. "
                + "Please try again later.\",\"timestamp\":\"" + Instant.now() + "\"}");
    }
}