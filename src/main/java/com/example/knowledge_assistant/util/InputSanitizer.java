package com.example.knowledge_assistant.util;

public final class InputSanitizer {

    private InputSanitizer() {}

    /** Removes control characters and collapses whitespace so the question is plain, tidy text. */
    public static String clean(String text) {
        if (text == null) {
            return "";
        }
        return text.replaceAll("[\\p{Cntrl}&&[^\\n\\t]]", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }
}