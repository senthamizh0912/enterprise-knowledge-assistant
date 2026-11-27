package com.example.knowledge_assistant.service;

import com.example.knowledge_assistant.util.ChunkData;
import com.example.knowledge_assistant.util.ExtractedPage;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ChunkingServiceTest {

    private final ChunkingService service = new ChunkingService();

    @Test
    void emptyInputGivesNoChunks() {
        assertTrue(service.chunkPages(List.of()).isEmpty());
    }

    @Test
    void keepsPageNumbersAndNumbersChunksInOrder() {
        List<ExtractedPage> pages = List.of(
                new ExtractedPage(1, "word ".repeat(500)),
                new ExtractedPage(2, "short page two"));

        List<ChunkData> chunks = service.chunkPages(pages);

        assertTrue(chunks.size() > 2);
        for (int i = 0; i < chunks.size(); i++) {
            assertEquals(i, chunks.get(i).chunkIndex());
        }
        assertEquals(1, chunks.get(0).pageNumber());
        assertEquals(2, chunks.get(chunks.size() - 1).pageNumber());
    }
}