package com.example.knowledge_assistant.dto;

import com.example.knowledge_assistant.model.Document;
import com.example.knowledge_assistant.model.DocumentStatus;
import java.time.Instant;
import java.util.UUID;

public record DocumentResponse(
        UUID id,
        String title,
        String fileName,
        String fileType,
        long fileSize,
        DocumentStatus status,
        String department,
        Instant createdAt) {

    public static DocumentResponse from(Document document) {
        return new DocumentResponse(
                document.getId(),
                document.getTitle(),
                document.getFileName(),
                document.getFileType(),
                document.getFileSize(),
                document.getStatus(),
                document.getDepartment(),
                document.getCreatedAt());
    }
}