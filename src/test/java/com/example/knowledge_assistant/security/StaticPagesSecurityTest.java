package com.example.knowledge_assistant.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
// Proves the web page loads without a token while the API stays protected.
// Needs the database running locally (docker compose up -d), like the other context tests.
@SpringBootTest
class StaticPagesSecurityTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private FilterChainProxy securityFilterChain;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        // The security filters must be added by hand, otherwise MockMvc skips them
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(securityFilterChain)
                .build();
    }

    @Test
    void homePageIsPublic() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().isOk());
    }

    @Test
    void scriptAndStylesheetArePublic() throws Exception {
        mockMvc.perform(get("/app.js")).andExpect(status().isOk());
        mockMvc.perform(get("/styles.css")).andExpect(status().isOk());
    }

    @Test
    void apiStillRequiresLogin() throws Exception {
        mockMvc.perform(get("/api/v1/documents")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/chat/history")).andExpect(status().isUnauthorized());
    }
    @Test
    void introFilesAndLogoArePublic() throws Exception {
        mockMvc.perform(get("/config.js")).andExpect(status().isOk());
        mockMvc.perform(get("/intro.js")).andExpect(status().isOk());
        mockMvc.perform(get("/assets/intro.mp4")).andExpect(status().isOk());
        mockMvc.perform(get("/assets/logo-mark.png")).andExpect(status().isOk());
    }

    @Test
    void preflightFromAllowedFrontendIsAccepted() throws Exception {
        mockMvc.perform(options("/api/v1/auth/login")
                        .header("Origin", "http://localhost:8080")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "authorization,content-type"))
                .andExpect(status().isOk());
    }
    @Test
    void unknownFilesAreNotPublic() throws Exception {
        // Only the exact page files are open. Anything else without a token is rejected.
        mockMvc.perform(get("/secret.txt")).andExpect(status().isUnauthorized());
    }
}