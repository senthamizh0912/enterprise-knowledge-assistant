package com.example.knowledge_assistant.security;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;

// Writes our standard error JSON from inside the security layer.
// Messages passed in are fixed strings from our code, so no escaping is needed.
public final class SecurityResponseWriter {

    private SecurityResponseWriter() {
    }

    public static void write(HttpServletResponse response, int status, String message)
            throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(
                "{\"success\":false,\"message\":\"" + message
                        + "\",\"timestamp\":\"" + Instant.now() + "\"}");
    }
}