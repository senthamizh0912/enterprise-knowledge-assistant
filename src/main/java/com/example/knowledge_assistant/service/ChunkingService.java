package com.example.knowledge_assistant.service;

import com.example.knowledge_assistant.util.ChunkData;
import com.example.knowledge_assistant.util.ExtractedPage;
import com.example.knowledge_assistant.util.TextChunker;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class ChunkingService {

    private static final int CHUNK_SIZE = 900;
    private static final int OVERLAP = 150;

    public List<ChunkData> chunkPages(List<ExtractedPage> pages) {
        List<ChunkData> result = new ArrayList<>();
        int index = 0; // keeps counting across pages, so every chunk has a unique number

        for (ExtractedPage page : pages) {
            for (String piece : TextChunker.chunk(page.text(), CHUNK_SIZE, OVERLAP)) {
                result.add(new ChunkData(index++, page.pageNumber(), piece));
            }
        }
        return result;
    }
}