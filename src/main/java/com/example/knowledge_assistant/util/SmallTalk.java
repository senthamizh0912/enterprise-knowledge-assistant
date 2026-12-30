package com.example.knowledge_assistant.util;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/** Replies to greetings and thanks, so they are not searched for in documents. */
public final class SmallTalk {

    private static final Pattern GREETING = Pattern.compile(
            "(hi|hii+|hello|hey|hai|vanakkam|good (morning|afternoon|evening))( there)?");
    private static final Pattern THANKS = Pattern.compile(
            "(ok |okay )?(thanks|thank you|thankyou)( so much| very much)?");
    private static final Pattern GOODBYE = Pattern.compile("(bye|goodbye|good bye|see you)");

    private SmallTalk() {}

    /** Empty when the text is a real question, including "hi, what is the refund policy?". */
    public static Optional<String> reply(String text) {
        String plain = text.toLowerCase(Locale.ROOT)
                .replaceAll("[\\p{Punct}]", " ")
                .replaceAll("\\s+", " ")
                .trim();
        if (GREETING.matcher(plain).matches()) {
            return Optional.of("Hello! Ask me anything about your documents.");
        }
        if (THANKS.matcher(plain).matches()) {
            return Optional.of("You're welcome! Ask me another question any time.");
        }
        if (GOODBYE.matcher(plain).matches()) {
            return Optional.of("Goodbye! Your documents will be here when you return.");
        }
        return Optional.empty();
    }
}
