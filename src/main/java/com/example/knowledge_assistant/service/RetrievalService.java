package com.example.knowledge_assistant.service;

import com.example.knowledge_assistant.model.Role;
import com.example.knowledge_assistant.security.AuthenticatedUser;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class RetrievalService {

    private static final int TOP_K = 5;
    // Chunks less similar than this are dropped. Tune it after you have real documents.
    private static final double SIMILARITY_THRESHOLD = 0.45;

    private final VectorStore vectorStore;

    public List<Document> search(String question, AuthenticatedUser caller, UUID documentId) {
        SearchRequest.Builder request = SearchRequest.builder()
                .query(question)
                .topK(TOP_K)
                .similarityThreshold(SIMILARITY_THRESHOLD);

        Filter.Expression filter = buildFilter(caller, documentId);
        if (filter != null) {
            request.filterExpression(filter);
        }

        List<Document> results = vectorStore.similaritySearch(request.build());
        // Scores show how close each chunk was to the question (1.0 = identical)
        log.info("Retrieval: found={}, scores={}", results.size(),
                results.stream().map(Document::getScore).toList());
        return results;
    }

    // The filter runs inside the database search, so chunks the user may not see
    // never leave the database at all.
    private Filter.Expression buildFilter(AuthenticatedUser caller, UUID documentId) {
        FilterExpressionBuilder b = new FilterExpressionBuilder();
        boolean admin = caller.role() == Role.ADMIN;

        if (admin && documentId == null) {
            return null; // admins search everything
        }
        if (admin) {
            return b.eq("documentId", documentId.toString()).build();
        }
        if (documentId == null) {
            return b.eq("userId", caller.id().toString()).build();
        }
        return b.and(
                b.eq("userId", caller.id().toString()),
                b.eq("documentId", documentId.toString())).build();
    }
}