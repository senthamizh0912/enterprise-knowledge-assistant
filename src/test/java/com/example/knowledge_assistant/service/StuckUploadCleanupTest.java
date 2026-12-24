package com.example.knowledge_assistant.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.knowledge_assistant.model.Document;
import com.example.knowledge_assistant.model.DocumentStatus;
import com.example.knowledge_assistant.repository.DocumentRepository;
import java.util.List;
import org.junit.jupiter.api.Test;

class StuckUploadCleanupTest {

    private final DocumentRepository repository = mock(DocumentRepository.class);
    private final DocumentIngestionService ingestion = mock(DocumentIngestionService.class);

    @Test
    void removesChunksAndMarksTheDocument() {
        Document stuck = new Document();
        stuck.setStatus(DocumentStatus.PROCESSING);
        when(repository.findByStatusAndCreatedAtBefore(eq(DocumentStatus.PROCESSING), any()))
                .thenReturn(List.of(stuck));

        new StuckUploadCleanup(repository, ingestion).run(null);

        verify(ingestion).deleteChunks(stuck.getId());
        verify(repository).save(stuck);
        assertEquals(DocumentStatus.FAILED, stuck.getStatus());
    }
}
