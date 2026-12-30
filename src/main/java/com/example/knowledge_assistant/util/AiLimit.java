package com.example.knowledge_assistant.util;

/** Recognises the AI provider turning a request down because its usage limit is reached. */
public final class AiLimit {

    public static final String MESSAGE = "The AI is busy right now. Please try again in a minute. "
            + "If this continues, today's free limit may be used up.";

    private AiLimit() {}

    public static boolean isReached(Throwable problem) {
        // Libraries wrap the provider's exception, so look through all the causes
        for (Throwable t = problem; t != null; t = t.getCause()) {
            String text = String.valueOf(t.getMessage());
            if (text.startsWith("429") || text.contains("exceeded your current quota")
                    || text.contains("RESOURCE_EXHAUSTED")) {
                return true;
            }
        }
        return false;
    }
}
