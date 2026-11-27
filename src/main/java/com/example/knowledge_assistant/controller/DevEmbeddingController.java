package com.example.knowledge_assistant.controller;

import com.example.knowledge_assistant.dto.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// TEMPORARY: only to see embeddings working. We delete this in Step 15.
@RestController
@RequestMapping("/api/v1/dev")
@RequiredArgsConstructor
@Tag(name = "Dev (temporary)")
public class DevEmbeddingController {

    private final EmbeddingModel embeddingModel;

    @GetMapping("/embedding-demo")
    public ApiResponse<Map<String, Object>> demo() {
        String question = "How do I get my money back for a broken item?";
        String related = "Refund policy for damaged products";
        String unrelated = "Best pizza toppings for a party";

        List<float[]> vectors = embeddingModel.embed(List.of(question, related, unrelated));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("dimensions", vectors.get(0).length);

        List<Float> preview = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            preview.add(vectors.get(0)[i]);
        }
        result.put("firstFiveNumbersOfQuestion", preview);

        result.put("similarity_question_vs_refundPolicy", cosine(vectors.get(0), vectors.get(1)));
        result.put("similarity_question_vs_pizza", cosine(vectors.get(0), vectors.get(2)));

        return ApiResponse.ok("Embedding demo", result);
    }

    // 1.0 = same direction (same meaning), near 0 = unrelated
    private static double cosine(float[] a, float[] b) {
        double dot = 0;
        double normA = 0;
        double normB = 0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
            normA += a[i] * a[i];
            normB += b[i] * b[i];
        }
        return dot / (Math.sqrt(normA) * Math.sqrt(normB));
    }
}