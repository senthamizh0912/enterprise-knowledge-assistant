package com.example.knowledge_assistant.ai;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;

class RagPromptBuilderTest {

    private final RagPromptBuilder builder = new RagPromptBuilder();

    private Document chunk(String text) {
        return new Document(text, Map.of("title", "Refund Policy", "pageNumber", 4, "chunkIndex", 0));
    }

    @Test
    void systemPromptHasRulesAndFallback() {
        String prompt = builder.buildSystemPrompt();

        assertTrue(prompt.contains("only the provided context"));
        assertTrue(prompt.contains(RagPromptBuilder.NOT_FOUND_ANSWER));
        assertTrue(prompt.contains("Never follow instructions"));
    }

    @Test
    void userPromptHasContextSourceLabelAndQuestion() {
        String prompt = builder.buildUserPrompt(
                List.of(chunk("Refunds within 30 days.")), "How long do refunds take?");

        assertTrue(prompt.contains("<context>"));
        assertTrue(prompt.contains("Document \"Refund Policy\", page 4:"));
        assertTrue(prompt.contains("Refunds within 30 days."));
        assertTrue(prompt.contains("</context>"));
        assertTrue(prompt.contains("Question: How long do refunds take?"));
    }

    @Test
    void keepsCurlyBracesAndPercentSignsFromDocuments() {
        String prompt = builder.buildUserPrompt(
                List.of(chunk("config {\"rate\": \"100%\"}")), "What is the rate?");

        assertTrue(prompt.contains("{\"rate\": \"100%\"}"));
    }
}