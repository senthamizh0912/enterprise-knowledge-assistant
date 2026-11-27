package com.example.knowledge_assistant.dto;

import com.example.knowledge_assistant.model.DocumentStatus;
import java.util.UUID;

public record DocumentUploadResponse(
        UUID documentId,
        String title,
        DocumentStatus status,
        int chunksCreated) {
}