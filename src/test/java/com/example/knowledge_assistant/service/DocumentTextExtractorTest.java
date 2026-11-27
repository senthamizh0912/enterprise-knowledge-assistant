package com.example.knowledge_assistant.service;

import com.example.knowledge_assistant.util.ExtractedPage;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DocumentTextExtractorTest {

    private final DocumentTextExtractor extractor = new DocumentTextExtractor();

    @Test
    void extractsTextFile() throws IOException {
        var file = new MockMultipartFile("file", "notes.txt", "text/plain", "Hello text".getBytes());

        List<ExtractedPage> pages = extractor.extract(file);

        assertEquals(1, pages.size());
        assertEquals("Hello text", pages.get(0).text());
    }

    @Test
    void extractsMarkdownFile() throws IOException {
        var file = new MockMultipartFile("file", "readme.md", "text/markdown", "# Title".getBytes());

        assertEquals("# Title", extractor.extract(file).get(0).text());
    }

    @Test
    void extractsPdfPageByPage() throws IOException {
        var file = new MockMultipartFile("file", "policy.pdf", "application/pdf",
                createPdf("Page one text", "Page two text"));

        List<ExtractedPage> pages = extractor.extract(file);

        assertEquals(2, pages.size());
        assertEquals(1, pages.get(0).pageNumber());
        assertTrue(pages.get(0).text().contains("Page one text"));
        assertEquals(2, pages.get(1).pageNumber());
    }

    @Test
    void rejectsUnsupportedType() {
        var file = new MockMultipartFile("file", "image.png", "image/png", new byte[]{1});

        assertThrows(IllegalArgumentException.class, () -> extractor.extract(file));
    }

    // Builds a small real PDF in memory so we need no test file on disk
    private byte[] createPdf(String... pageTexts) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            for (String text : pageTexts) {
                PDPage page = new PDPage();
                doc.addPage(page);
                try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                    cs.beginText();
                    cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                    cs.newLineAtOffset(50, 700);
                    cs.showText(text);
                    cs.endText();
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        }
    }
}