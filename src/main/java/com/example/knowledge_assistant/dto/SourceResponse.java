package com.example.knowledge_assistant.dto;

public record SourceResponse(String documentId, String documentTitle, Integer page, Integer chunkIndex) {
}