package com.example.knowledge_assistant.dto;

import java.util.List;

public record ChatResponse(String answer, List<SourceResponse> sources) {
}