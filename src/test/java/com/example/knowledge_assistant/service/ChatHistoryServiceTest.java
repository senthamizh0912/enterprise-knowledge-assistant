package com.example.knowledge_assistant.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.knowledge_assistant.dto.ChatResponse;
import com.example.knowledge_assistant.dto.SourceResponse;
import com.example.knowledge_assistant.model.ChatMessage;
import com.example.knowledge_assistant.repository.ChatMessageRepository;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Pageable;

class ChatHistoryServiceTest {

    private final ChatMessageRepository repository = mock(ChatMessageRepository.class);
    private final ChatHistoryService service = new ChatHistoryService(repository);

    @Test
    void recordSavesQuestionAnswerAndSources() {
        UUID userId = UUID.randomUUID();
        UUID documentId = UUID.randomUUID();
        var response = new ChatResponse("Full refund within 30 days.",
                List.of(new SourceResponse("doc-1", "Refund Policy", 1, 0, null)));

        service.record(userId, documentId, "Refund for damaged items?", response);

        ArgumentCaptor<ChatMessage> captor = ArgumentCaptor.forClass(ChatMessage.class);
        verify(repository).save(captor.capture());
        ChatMessage saved = captor.getValue();
        assertEquals(userId, saved.getUserId());
        assertEquals(documentId, saved.getDocumentId());
        assertEquals("Refund for damaged items?", saved.getQuestion());
        assertEquals("Full refund within 30 days.", saved.getAnswer());
        assertEquals(1, saved.getSources().size());
    }

    @Test
    void recordNeverThrowsWhenSavingFails() {
        when(repository.save(any(ChatMessage.class))).thenThrow(new RuntimeException("db down"));

        assertDoesNotThrow(() -> service.record(UUID.randomUUID(), null, "Q?",
                new ChatResponse("A", List.of())));
    }

    @Test
    void listFixesBadPageAndCapsPageSize() {
        UUID userId = UUID.randomUUID();
        when(repository.findByUserIdOrderByCreatedAtDesc(eq(userId), any(Pageable.class)))
                .thenReturn(List.of());

        service.list(userId, -3, 500);

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findByUserIdOrderByCreatedAtDesc(eq(userId), captor.capture());
        assertEquals(0, captor.getValue().getPageNumber());
        assertEquals(50, captor.getValue().getPageSize());
    }
}