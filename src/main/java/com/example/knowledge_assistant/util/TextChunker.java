package com.example.knowledge_assistant.util;

import java.util.ArrayList;
import java.util.List;

public final class TextChunker {

    private TextChunker() {}

    public static List<String> chunk(String text, int chunkSize, int overlap) {
        if (chunkSize <= 0) {
            throw new IllegalArgumentException("chunkSize must be positive");
        }
        if (overlap < 0 || overlap >= chunkSize) {
            throw new IllegalArgumentException("overlap must be >= 0 and < chunkSize");
        }

        List<String> chunks = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return chunks;
        }

        // Collapse repeated whitespace so chunks are not full of blank lines
        String clean = text.replaceAll("\\s+", " ").trim();

        int step = chunkSize - overlap;
        int start = 0;

        while (start < clean.length()) {
            int end = Math.min(start + chunkSize, clean.length());

            // Try to end at a space so we do not cut a word in half
            if (end < clean.length()) {
                int lastSpace = clean.lastIndexOf(' ', end);
                if (lastSpace > start + step) {
                    end = lastSpace;
                }
            }

            String piece = clean.substring(start, end).trim();
            if (!piece.isEmpty()) {
                chunks.add(piece);
            }

            if (end >= clean.length()) {
                break;
            }
            start = end - overlap;
        }
        return chunks;
    }
}