package com.example.knowledge_assistant.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;

class SourceSelectorTest {

    private static Document chunk(String text) {
        return Document.builder().text(text).build();
    }

    @Test
    void keepsOnlyTheChunkThatMatchesTheAnswer() {
        Document refunds = chunk("Refund Method: Credit Card; Refund Timeline: 3-5 business days");
        Document kindle = chunk("Return Window (7 days): Kindle books that have not been read");
        Document fees = chunk("Late fee: 20% of the item price");

        List<Document> result = SourceSelector.select(
                "Credit card refunds take 3-5 business days.", List.of(refunds, kindle, fees));

        assertEquals(List.of(refunds), result);
    }

    @Test
    void citesEverythingWhenNothingMatches() {
        List<Document> chunks = List.of(chunk("alpha beta"), chunk("gamma delta"));

        assertEquals(chunks, SourceSelector.select("zzz qqq", chunks));
    }

    @Test
    void singleChunkIsReturnedAsIs() {
        List<Document> chunks = List.of(chunk("only one"));

        assertEquals(chunks, SourceSelector.select("anything", chunks));
    }

    @Test
    void neverReturnsMoreThanThreeChunks() {
        List<Document> chunks = List.of(chunk("refund days"), chunk("refund days"),
                chunk("refund days"), chunk("refund days"), chunk("extra"));

        List<Document> result = SourceSelector.select("refund days", chunks);

        assertTrue(result.size() <= 3);
    }
}