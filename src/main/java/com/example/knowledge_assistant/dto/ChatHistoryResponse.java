package com.example.knowledge_assistant.dto;

import com.example.knowledge_assistant.model.ChatMessage;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ChatHistoryResponse(
        UUID id,
        UUID documentId,
        String question,
        String answer,
        List<SourceResponse> sources,
        Instant createdAt) {

    public static ChatHistoryResponse from(ChatMessage message) {
        return new ChatHistoryResponse(
                message.getId(),
                message.getDocumentId(),
                message.getQuestion(),
                message.getAnswer(),
                message.getSources() == null ? List.of() : message.getSources(),
                message.getCreatedAt());
    }
}