package com.example.knowledge_assistant.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record ChatRequest(
        @NotBlank(message = "Question is required")
        @Size(max = 1000, message = "Question must be at most 1000 characters")
        String question,

        // Optional: limit the question to one document
        UUID documentId,

        // Optional: what was asked just before, so "what about debit cards?" makes sense
        @Size(max = 1000, message = "Previous question must be at most 1000 characters")
        String previousQuestion) {
}