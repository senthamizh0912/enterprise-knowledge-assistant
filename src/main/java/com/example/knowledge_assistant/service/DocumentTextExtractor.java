package com.example.knowledge_assistant.service;

import com.example.knowledge_assistant.util.ExtractedPage;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import com.example.knowledge_assistant.util.TableNormalizer;
@Service
public class DocumentTextExtractor {

    public List<ExtractedPage> extract(MultipartFile file) throws IOException {
        String name = file.getOriginalFilename();
        if (name == null || !name.contains(".")) {
            throw new IllegalArgumentException("File must have an extension");
        }
        String extension = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);

        return switch (extension) {
            case "pdf" -> extractPdf(file.getBytes());
            case "txt", "md" -> extractPlainText(file.getBytes());
            default -> throw new IllegalArgumentException("Unsupported file type: " + extension);
        };
    }

    private List<ExtractedPage> extractPdf(byte[] bytes) throws IOException {
        List<ExtractedPage> pages = new ArrayList<>();

        // try-with-resources closes the PDF automatically, even if an error happens
        try (PDDocument pdf = Loader.loadPDF(bytes)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            for (int page = 1; page <= pdf.getNumberOfPages(); page++) {
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                String text = stripper.getText(pdf).trim();
                if (!text.isEmpty()) {
                    pages.add(new ExtractedPage(page, text));
                }
            }
        }
        return pages;
    }

    private List<ExtractedPage> extractPlainText(byte[] bytes) {
        String text = TableNormalizer.normalize(new String(bytes, StandardCharsets.UTF_8)).trim();
        if (text.isEmpty()) {
            return List.of();
        }
        // Plain text has no real pages, so we treat the whole file as page 1
        return List.of(new ExtractedPage(1, text));
    }
}