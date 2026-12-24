package com.example.knowledge_assistant.dto;

public record SourceResponse(String documentId, String documentTitle, Integer page, Integer chunkIndex,
                             // The passage itself. Sent with live answers only, never saved in history.
                             String text) {

    public SourceResponse withoutText() {
        return new SourceResponse(documentId, documentTitle, page, chunkIndex, null);
    }
}
