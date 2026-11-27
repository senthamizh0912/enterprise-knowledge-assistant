package com.example.knowledge_assistant.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.knowledge_assistant.model.Role;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

class RateLimitFilterTest {

    private final RateLimitFilter filter = new RateLimitFilter();

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private MockHttpServletResponse call(String method, String uri, String ip) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
        request.setRemoteAddr(ip);
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response;
    }

    private void loginAs(UUID userId) {
        var principal = new AuthenticatedUser(userId, "user@example.com", Role.USER);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, List.of()));
    }

    @Test
    void blocksLoginAfterTheAuthLimit() throws Exception {
        for (int i = 0; i < RateLimitFilter.AUTH_LIMIT; i++) {
            assertEquals(200, call("POST", "/api/v1/auth/login", "10.0.0.1").getStatus());
        }

        MockHttpServletResponse blocked = call("POST", "/api/v1/auth/login", "10.0.0.1");

        assertEquals(429, blocked.getStatus());
        assertNotNull(blocked.getHeader("Retry-After"));
        assertTrue(blocked.getContentAsString().contains("Too many requests"));
    }

    @Test
    void differentIpAddressesHaveSeparateCounters() throws Exception {
        for (int i = 0; i <= RateLimitFilter.AUTH_LIMIT; i++) {
            call("POST", "/api/v1/auth/login", "10.0.0.1");
        }

        assertEquals(200, call("POST", "/api/v1/auth/login", "10.0.0.2").getStatus());
    }

    @Test
    void chatLimitIsPerUserNotPerIp() throws Exception {
        loginAs(UUID.randomUUID());
        for (int i = 0; i < RateLimitFilter.CHAT_LIMIT; i++) {
            assertEquals(200, call("POST", "/api/v1/chat", "10.0.0.5").getStatus());
        }
        assertEquals(429, call("POST", "/api/v1/chat", "10.0.0.5").getStatus());

        loginAs(UUID.randomUUID()); // a different user on the same IP
        assertEquals(200, call("POST", "/api/v1/chat", "10.0.0.5").getStatus());
    }

    @Test
    void healthChecksAreNeverLimited() throws Exception {
        for (int i = 0; i < RateLimitFilter.GENERAL_LIMIT + 50; i++) {
            assertEquals(200, call("GET", "/actuator/health", "10.0.0.9").getStatus());
        }
    }
}