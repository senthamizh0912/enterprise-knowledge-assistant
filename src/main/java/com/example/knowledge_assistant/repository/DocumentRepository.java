package com.example.knowledge_assistant.repository;

import com.example.knowledge_assistant.model.Document;
import com.example.knowledge_assistant.model.DocumentStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DocumentRepository extends JpaRepository<Document, UUID> {

    List<Document> findAllByOrderByCreatedAtDesc();

    List<Document> findByUploadedByIdOrderByCreatedAtDesc(UUID ownerId);

    Optional<Document> findByIdAndUploadedById(UUID id, UUID ownerId);

    List<Document> findByStatusAndCreatedAtBefore(DocumentStatus status, Instant time);
}