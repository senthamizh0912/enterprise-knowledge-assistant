package com.example.knowledge_assistant.service;

import com.example.knowledge_assistant.exception.DocumentProcessingException;
import com.example.knowledge_assistant.util.ChunkData;
import com.example.knowledge_assistant.util.ExtractedPage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentIngestionService {

    private final DocumentTextExtractor textExtractor;
    private final ChunkingService chunkingService;
    private final VectorStore vectorStore;

    /** Extracts, chunks, embeds and stores a file. Returns how many chunks were stored. */
    public int ingest(UUID documentId, UUID ownerId, String title, MultipartFile file) {
        List<ExtractedPage> pages;
        try {
            pages = textExtractor.extract(file);
        } catch (IOException e) {
            throw new DocumentProcessingException("Could not read the uploaded file", e);
        }

        List<ChunkData> chunks = chunkingService.chunkPages(pages);
        if (chunks.isEmpty()) {
            throw new DocumentProcessingException("No readable text found in the document");
        }

        // Full name used because your entity is also called Document
        List<org.springframework.ai.document.Document> aiDocuments = chunks.stream()
                .map(chunk -> new org.springframework.ai.document.Document(
                        chunk.content(),
                        Map.of(
                                "documentId", documentId.toString(),
                                "userId", ownerId.toString(),
                                "title", title,
                                "pageNumber", chunk.pageNumber(),
                                "chunkIndex", chunk.chunkIndex())))
                .toList();

        // This is where each chunk is turned into an embedding and saved
        vectorStore.add(aiDocuments);
        log.info("Ingested {} chunks for document {}", aiDocuments.size(), documentId);
        return aiDocuments.size();
    }

    /** Removes all stored chunks of one document (used when a document is deleted). */
    public void deleteChunks(UUID documentId) {
        FilterExpressionBuilder b = new FilterExpressionBuilder();
        vectorStore.delete(b.eq("documentId", documentId.toString()).build());
    }
}