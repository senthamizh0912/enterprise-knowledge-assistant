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

        // Break the text into lines. A line that is too long for one chunk is
        // split by words; every other line stays whole.
        List<String> lines = new ArrayList<>();
        for (String line : normalize(text).split("\n")) {
            if (line.length() > chunkSize) {
                lines.addAll(splitLongLine(line, chunkSize, overlap));
            } else {
                lines.add(line);
            }
        }

        List<String> current = new ArrayList<>();
        int currentLength = 0;

        for (String line : lines) {
            int added = line.length() + (current.isEmpty() ? 0 : 1);

            if (!current.isEmpty() && currentLength + added > chunkSize) {
                chunks.add(String.join("\n", current).trim());

                // Start the next chunk with the last few lines for overlap
                current = tailWithin(current, overlap);
                currentLength = lengthOf(current);
                added = line.length() + (current.isEmpty() ? 0 : 1);

                // If the overlap leaves no room for this line, drop the overlap
                if (currentLength + added > chunkSize) {
                    current = new ArrayList<>();
                    currentLength = 0;
                    added = line.length();
                }
            }
            current.add(line);
            currentLength += added;
        }

        if (!current.isEmpty()) {
            String last = String.join("\n", current).trim();
            if (!last.isEmpty()) {
                chunks.add(last);
            }
        }
        return chunks;
    }

    // Keep line breaks (they hold table rows and headings) but clean the noise
    private static String normalize(String text) {
        return text.replace("\r\n", "\n")
                .replace('\r', '\n')
                .replaceAll("[ \\t\\u00A0]+", " ")
                .replaceAll(" ?\n ?", "\n")
                .replaceAll("\n{3,}", "\n\n")
                .trim();
    }

    // Last lines of a chunk whose total length fits inside the overlap
    private static List<String> tailWithin(List<String> lines, int overlap) {
        List<String> tail = new ArrayList<>();
        int length = 0;
        for (int i = lines.size() - 1; i >= 0; i--) {
            String line = lines.get(i);
            int added = line.length() + (tail.isEmpty() ? 0 : 1);
            if (length + added > overlap) {
                break;
            }
            tail.add(0, line);
            length += added;
        }
        return tail;
    }

    private static int lengthOf(List<String> lines) {
        int length = 0;
        for (int i = 0; i < lines.size(); i++) {
            length += lines.get(i).length() + (i == 0 ? 0 : 1);
        }
        return length;
    }

    // Your original word-based splitting, now used only for very long lines
    private static List<String> splitLongLine(String line, int chunkSize, int overlap) {
        List<String> pieces = new ArrayList<>();
        int step = chunkSize - overlap;
        int start = 0;
        while (start < line.length()) {
            int end = Math.min(start + chunkSize, line.length());
            if (end < line.length()) {
                int lastSpace = line.lastIndexOf(' ', end);
                if (lastSpace > start + step) {
                    end = lastSpace;
                }
            }
            String piece = line.substring(start, end).trim();
            if (!piece.isEmpty()) {
                pieces.add(piece);
            }
            if (end >= line.length()) {
                break;
            }
            start = end - overlap;
        }
        return pieces;
    }
}