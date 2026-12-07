package com.example.knowledge_assistant.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.knowledge_assistant.model.Role;
import com.example.knowledge_assistant.security.AuthenticatedUser;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import com.example.knowledge_assistant.config.RetrievalConfig;
class RetrievalServiceTest {

    private final VectorStore vectorStore = mock(VectorStore.class);
    private final RetrievalService service = new RetrievalService(vectorStore, new RetrievalConfig());

    private SearchRequest searchAs(Role role, UUID documentId) {
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of());
        var caller = new AuthenticatedUser(UUID.randomUUID(), "u@example.com", role);

        service.search("refund policy?", caller, documentId);

        ArgumentCaptor<SearchRequest> captor = ArgumentCaptor.forClass(SearchRequest.class);
        verify(vectorStore).similaritySearch(captor.capture());
        return captor.getValue();
    }

    @Test
    void userSearchIsFilteredByOwner() {
        SearchRequest request = searchAs(Role.USER, null);

        assertEquals(5, request.getTopK());
        assertNotNull(request.getFilterExpression());
    }

    @Test
    void adminSearchWithoutDocumentHasNoFilter() {
        SearchRequest request = searchAs(Role.ADMIN, null);

        assertNull(request.getFilterExpression());
    }

    @Test
    void adminSearchForOneDocumentIsFilteredByDocument() {
        SearchRequest request = searchAs(Role.ADMIN, UUID.randomUUID());

        assertNotNull(request.getFilterExpression());
    }
}