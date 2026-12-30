package com.example.knowledge_assistant.util;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class EdgeCaseUtilTest {

    @Test
    void onlyPureSmallTalkGetsAReadyReply() {
        assertTrue(SmallTalk.reply("Hello there!!").isPresent());
        assertTrue(SmallTalk.reply("Thank you.").isPresent());
        assertFalse(SmallTalk.reply("Hi, what is the refund policy?").isPresent());
        assertFalse(SmallTalk.reply("History of the company").isPresent());
    }

    @Test
    void spotsQuestionsAboutTheCallersOwnName() {
        assertTrue(SmallTalk.asksForOwnName("Say my name"));
        assertTrue(SmallTalk.asksForOwnName("What's my name?"));
        assertFalse(SmallTalk.asksForOwnName("What is my name on the offer letter?"));
    }

    @Test
    void findsTheProviderLimitInsideAWrappedException() {
        Exception limit = new RuntimeException("429 . You exceeded your current quota");
        assertTrue(AiLimit.isReached(new IllegalStateException("search did not complete", limit)));
        assertFalse(AiLimit.isReached(new RuntimeException("Connection refused")));
    }
}
