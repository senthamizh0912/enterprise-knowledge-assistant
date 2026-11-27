package com.example.knowledge_assistant.util;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TextChunkerTest {

    @Test
    void returnsEmptyListForBlankText() {
        assertTrue(TextChunker.chunk("   ", 100, 20).isEmpty());
        assertTrue(TextChunker.chunk(null, 100, 20).isEmpty());
    }

    @Test
    void shortTextBecomesOneChunk() {
        List<String> chunks = TextChunker.chunk("Hello world", 100, 20);
        assertEquals(1, chunks.size());
        assertEquals("Hello world", chunks.get(0));
    }

    @Test
    void longTextIsSplitAndNoChunkIsTooLong() {
        String text = "word ".repeat(1000);
        List<String> chunks = TextChunker.chunk(text, 200, 40);

        assertTrue(chunks.size() > 1);
        chunks.forEach(c -> assertTrue(c.length() <= 200));
    }

    @Test
    void consecutiveChunksOverlap() {
        String text = "alpha beta gamma delta epsilon zeta eta theta iota kappa lambda mu";
        List<String> chunks = TextChunker.chunk(text, 30, 10);

        assertTrue(chunks.size() > 1);
        String tailOfFirst = chunks.get(0).substring(chunks.get(0).length() - 5);
        assertTrue(chunks.get(1).contains(tailOfFirst.trim()));
    }

    @Test
    void invalidOverlapThrows() {
        assertThrows(IllegalArgumentException.class, () -> TextChunker.chunk("abc", 10, 10));
    }
}