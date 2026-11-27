package com.example.knowledge_assistant.util;

// One piece of a document, ready to be embedded and stored
public record ChunkData(int chunkIndex, int pageNumber, String content) {}