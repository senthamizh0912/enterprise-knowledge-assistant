package com.example.knowledge_assistant.util;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TableNormalizerTest {

    private static List<String> lines(String text) {
        return List.of(text.split("\n", -1));
    }

    @Test
    void refundTable_everyMethodKeepsItsOwnTimeline() {
        String input = "Refund Timeline\tRefund Method\n"
                + "2-3 hours\tAmazon.com Gift Card or Gift Card balance\n"
                + "3-5 business days\tCredit Card\n"
                + "Up to 10 business days\tDebit card\n"
                + "Checking account\n"
                + "EBT Card\n"
                + "Up to 30 days\tPrepaid credit card\n"
                + "No refund issued\tPromotional certificate\n"
                + "Return Window\n"
                + "Most items can be returned within 30 days of delivery - some exceptions include:\n";

        List<String> result = lines(TableNormalizer.normalize(input));

        assertTrue(result.contains("Refund Method: Credit Card; Refund Timeline: 3-5 business days"));
        assertTrue(result.contains("Refund Method: Debit card; Refund Timeline: Up to 10 business days"));
        assertTrue(result.contains("Refund Method: Checking account; Refund Timeline: Up to 10 business days"));
        // "EBT Card" looks like a heading but is a table cell, so it must keep its timeline
        assertTrue(result.contains("Refund Method: EBT Card; Refund Timeline: Up to 10 business days"));
        assertTrue(result.contains("Refund Method: Prepaid credit card; Refund Timeline: Up to 30 days"));
        assertTrue(result.contains("Refund Method: Promotional certificate; Refund Timeline: No refund issued"));
        // the header row is replaced by the labels, and the next heading stays untouched
        assertFalse(result.contains("Refund Timeline\tRefund Method"));
        assertTrue(result.contains("Return Window"));
    }

    @Test
    void keyWithItems_usesTheHeadingAndStopsAtTheNextHeading() {
        String input = "Return Window\n"
                + "Most items sold on Amazon.com can be returned within 30 days of delivery - some exceptions include:\n"
                + "\n"
                + "7 days\t\n"
                + "Digital books accidentally purchased.\n"
                + "Songs or albums accidentally purchased\n"
                + "90 days\t\n"
                + "Mattresses (excluding crib mattresses)\n"
                + "Items That You Can't Return\n"
                + "Some products are non-returnable, such as the following:\n";

        List<String> result = lines(TableNormalizer.normalize(input));

        assertTrue(result.contains("Return Window (7 days): Digital books accidentally purchased."));
        assertTrue(result.contains("Return Window (7 days): Songs or albums accidentally purchased"));
        assertTrue(result.contains("Return Window (90 days): Mattresses (excluding crib mattresses)"));
        assertTrue(result.contains("Items That You Can't Return"));
    }

    @Test
    void keyWithItems_withoutAHeadingUsesJustTheKey() {
        assertEquals("7 days: Kindle books.", TableNormalizer.normalize("7 days\t\r\nKindle books.\r\n").trim());
    }

    @Test
    void threeColumnTable_keepsCellsSeparated() {
        String input = "Fee\tDescription\tAmount\nLate fee\tYou may be charged.\t20% of the item price\n";

        List<String> result = lines(TableNormalizer.normalize(input));

        assertTrue(result.contains("Fee | Description | Amount"));
        assertTrue(result.contains("Late fee | You may be charged. | 20% of the item price"));
    }

    @Test
    void textWithoutTabs_isReturnedUnchanged() {
        String input = "Hello world.\n\nSecond paragraph.";
        assertEquals(input, TableNormalizer.normalize(input));
    }

    @Test
    void nullAndEmpty_giveAnEmptyString() {
        assertEquals("", TableNormalizer.normalize(null));
        assertEquals("", TableNormalizer.normalize(""));
    }
}