package com.example.knowledge_assistant.util;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.ai.document.Document;

/**
 * Picks the retrieved chunks the answer actually used, so citations are not "all five every time".
 * Words found in EVERY retrieved chunk say nothing about which chunk was used, so they are ignored.
 * Each chunk is then scored by how many of the remaining answer words it contains.
 */
public final class SourceSelector {

    private static final int MAX_SOURCES = 3;
    private static final double KEEP_RATIO = 0.6; // keep chunks scoring at least 60% of the best

    private SourceSelector() {
    }

    public static List<Document> select(String answer, List<Document> chunks) {
        if (chunks.size() <= 1) {
            return chunks;
        }
        List<Set<String>> chunkWords = chunks.stream().map(c -> words(c.getText())).toList();

        Set<String> useful = words(answer);
        useful.removeIf(word -> chunkWords.stream().allMatch(set -> set.contains(word)));

        int[] scores = new int[chunks.size()];
        int best = 0;
        for (int i = 0; i < chunks.size(); i++) {
            for (String word : useful) {
                if (chunkWords.get(i).contains(word)) {
                    scores[i]++;
                }
            }
            best = Math.max(best, scores[i]);
        }
        if (best == 0) {
            return chunks; // cannot tell the chunks apart, so cite everything that was retrieved
        }

        int threshold = (int) Math.ceil(best * KEEP_RATIO);
        List<Integer> picked = new ArrayList<>();
        for (int i = 0; i < scores.length; i++) {
            if (scores[i] >= threshold) {
                picked.add(i);
            }
        }
        picked.sort((a, b) -> Integer.compare(scores[b], scores[a])); // stable: ties keep their order

        List<Document> result = new ArrayList<>();
        picked.stream().limit(MAX_SOURCES).sorted().forEach(i -> result.add(chunks.get(i)));
        return result;
    }

    // Lower-case words of 3+ letters, plus any token with a digit (so "10" and "30" count)
    private static Set<String> words(String text) {
        Set<String> result = new HashSet<>();
        if (text == null) {
            return result;
        }
        for (String word : text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")) {
            if (word.length() >= 3 || word.chars().anyMatch(Character::isDigit)) {
                result.add(word);
            }
        }
        return result;
    }
}