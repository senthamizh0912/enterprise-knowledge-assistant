package com.example.knowledge_assistant.service;

import com.example.knowledge_assistant.model.Document;
import com.example.knowledge_assistant.model.DocumentStatus;
import com.example.knowledge_assistant.repository.DocumentRepository;
import java.time.Duration;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * If the server stops in the middle of an upload, the document stays PROCESSING forever.
 * At startup, mark such documents FAILED and remove their half-stored chunks.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class StuckUploadCleanup implements ApplicationRunner {

    // Newer uploads may still be running on the old server while a new one starts during a deploy
    private static final Duration STUCK_AFTER = Duration.ofMinutes(10);

    private final DocumentRepository documentRepository;
    private final DocumentIngestionService ingestionService;

    @Override
    public void run(ApplicationArguments args) {
        Instant cutoff = Instant.now().minus(STUCK_AFTER);
        for (Document document : documentRepository
                .findByStatusAndCreatedAtBefore(DocumentStatus.PROCESSING, cutoff)) {
            try {
                ingestionService.deleteChunks(document.getId());
                document.setStatus(DocumentStatus.FAILED);
                documentRepository.save(document);
                log.info("Cleaned up unfinished upload: id={}", document.getId());
            } catch (RuntimeException e) {
                // Never stop the app from starting because of this
                log.warn("Could not clean up unfinished upload {}", document.getId(), e);
            }
        }
    }
}
