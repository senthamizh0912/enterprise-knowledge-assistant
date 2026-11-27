package com.example.knowledge_assistant.security;

import com.example.knowledge_assistant.model.Role;
import java.util.UUID;

public record AuthenticatedUser(UUID id, String email, Role role) {
}