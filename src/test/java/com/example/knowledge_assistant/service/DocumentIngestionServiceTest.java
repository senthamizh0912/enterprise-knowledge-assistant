package com.example.knowledge_assistant.service;

import com.example.knowledge_assistant.exception.DocumentProcessingException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.mock.web.MockMultipartFile;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class DocumentIngestionServiceTest {

    private final VectorStore vectorStore = mock(VectorStore.class);
    private final DocumentIngestionService service = new DocumentIngestionService(
            new DocumentTextExtractor(), new ChunkingService(), vectorStore);

    @Test
    @SuppressWarnings("unchecked")
    void storesChunksWithMetadata() {
        UUID documentId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        var file = new MockMultipartFile("file", "policy.txt", "text/plain",
                "Refund policy text ".repeat(100).getBytes());

        int count = service.ingest(documentId, ownerId, "Refund Policy", file);

        ArgumentCaptor<List<org.springframework.ai.document.Document>> captor =
                ArgumentCaptor.forClass(List.class);
        verify(vectorStore).add(captor.capture());
        List<org.springframework.ai.document.Document> stored = captor.getValue();

        assertTrue(count > 1);
        assertEquals(count, stored.size());
        Map<String, Object> metadata = stored.get(0).getMetadata();
        assertEquals(documentId.toString(), metadata.get("documentId"));
        assertEquals(ownerId.toString(), metadata.get("userId"));
        assertEquals("Refund Policy", metadata.get("title"));
        assertEquals(1, metadata.get("pageNumber"));
    }

    @Test
    void rejectsFileWithNoText() {
        var file = new MockMultipartFile("file", "empty.txt", "text/plain", new byte[0]);

        assertThrows(DocumentProcessingException.class,
                () -> service.ingest(UUID.randomUUID(), UUID.randomUUID(), "Empty", file));
    }
}