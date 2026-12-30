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

    private static final Pattern ABOUT_APP = Pattern.compile(
            "who are you|what are you|what can you do|how can you help( me)?|help");
    private static final Pattern OWN_NAME = Pattern.compile(
            "((say|tell me|do you know|what is|what s|whats) )?my name( please)?|who am i");

    private SmallTalk() {}

    /** True for "say my name" or "who am I": the answer is in the account, not in the documents. */
    public static boolean asksForOwnName(String text) {
        return OWN_NAME.matcher(normalize(text)).matches();
    }

    private static String normalize(String text) {
        return text.toLowerCase(Locale.ROOT)
                .replaceAll("[\\p{Punct}]", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    /** Empty when the text is a real question, including "hi, what is the refund policy?". */
    public static Optional<String> reply(String text) {
        String plain = normalize(text);
        if (GREETING.matcher(plain).matches()) {
            return Optional.of("Hello! Ask me anything about your documents.");
        }
        if (THANKS.matcher(plain).matches()) {
            return Optional.of("You're welcome! Ask me another question any time.");
        }
        if (GOODBYE.matcher(plain).matches()) {
            return Optional.of("Goodbye! Your documents will be here when you return.");
        }
        if (ABOUT_APP.matcher(plain).matches()) {
            return Optional.of("I am Recallix. I answer questions from your uploaded documents "
                    + "and show where each answer came from.");
        }
        return Optional.empty();
    }
}
