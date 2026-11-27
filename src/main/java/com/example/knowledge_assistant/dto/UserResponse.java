package com.example.knowledge_assistant.dto;

import com.example.knowledge_assistant.model.Role;
import com.example.knowledge_assistant.model.User;
import java.time.Instant;
import java.util.UUID;

// Deliberately has no password field
public record UserResponse(
        UUID id,
        String email,
        String fullName,
        Role role,
        Instant createdAt) {

    public static UserResponse from(User user) {
        return new UserResponse(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getRole(),
                user.getCreatedAt());
    }
}