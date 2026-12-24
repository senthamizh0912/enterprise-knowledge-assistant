package com.example.knowledge_assistant.service;

import com.example.knowledge_assistant.config.RetrievalConfig;
import com.example.knowledge_assistant.model.Role;
import com.example.knowledge_assistant.security.AuthenticatedUser;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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

    private final VectorStore vectorStore;
    private final RetrievalConfig config;

    public List<Document> search(String question, AuthenticatedUser caller, UUID documentId) {
        return inDocumentOrder(find(question, caller, documentId));
    }

    /**
     * For a follow-up question. Searches twice, with the new question alone and together with
     * the earlier one, then takes results from both in turn. A change of topic still works.
     */
    public List<Document> searchFollowUp(String question, String previous,
                                         AuthenticatedUser caller, UUID documentId) {
        List<Document> alone = find(question, caller, documentId);
        List<Document> together = find(previous + " " + question, caller, documentId);

        Map<String, Document> merged = new LinkedHashMap<>();
        for (int i = 0; i < Math.max(alone.size(), together.size()); i++) {
            if (i < together.size()) merged.putIfAbsent(together.get(i).getId(), together.get(i));
            if (i < alone.size()) merged.putIfAbsent(alone.get(i).getId(), alone.get(i));
        }
        return inDocumentOrder(merged.values().stream().limit(config.getTopK()).toList());
    }

    private List<Document> find(String question, AuthenticatedUser caller, UUID documentId) {
        SearchRequest.Builder request = SearchRequest.builder()
                .query(question)
                .topK(config.getTopK())
                .similarityThreshold(config.getSimilarityThreshold());

        Filter.Expression filter = buildFilter(caller, documentId);
        if (filter != null) {
            request.filterExpression(filter);
        }

        List<Document> results = vectorStore.similaritySearch(request.build());
        // chunks and scores are in relevance order here, before the reordering below
        log.info("Retrieval: found={}, topK={}, threshold={}, chunks={}, scores={}",
                results.size(), config.getTopK(), config.getSimilarityThreshold(),
                results.stream().map(d -> d.getMetadata().get("chunkIndex")).toList(),
                results.stream().map(Document::getScore).toList());
        return results;
    }

    // A paragraph often depends on the heading in the chunk before it. Reading the chunks
    // in document order puts each heading right above its paragraphs.
    // sorted() is stable, so chunks without metadata keep their original order.
    private List<Document> inDocumentOrder(List<Document> chunks) {
        return chunks.stream()
                .sorted(Comparator
                        .comparing((Document d) -> String.valueOf(d.getMetadata().get("documentId")))
                        .thenComparingInt(this::chunkIndexOf))
                .toList();
    }

    private int chunkIndexOf(Document document) {
        Object value = document.getMetadata().get("chunkIndex");
        return value instanceof Number number ? number.intValue() : Integer.MAX_VALUE;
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