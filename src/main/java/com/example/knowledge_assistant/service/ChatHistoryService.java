package com.example.knowledge_assistant.service;

import com.example.knowledge_assistant.dto.ChatHistoryResponse;
import com.example.knowledge_assistant.dto.ChatResponse;
import com.example.knowledge_assistant.dto.SourceResponse;
import com.example.knowledge_assistant.model.ChatMessage;
import com.example.knowledge_assistant.repository.ChatMessageRepository;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class ChatHistoryService {

    private static final int MAX_PAGE_SIZE = 50;

    private final ChatMessageRepository repository;

    /** Saves one question and answer. Never throws: losing a history row must not lose the answer. */
    public void record(UUID userId, UUID documentId, String question, ChatResponse response) {
        try {
            ChatMessage message = new ChatMessage();
            message.setUserId(userId);
            message.setDocumentId(documentId);
            message.setQuestion(question);
            message.setAnswer(response.answer());
            // Copy without the passage text, so a deleted document does not live on in history
            message.setSources(response.sources().stream().map(SourceResponse::withoutText).toList());
            repository.save(message);
        } catch (RuntimeException e) {
            log.warn("Could not save chat history for user {}", userId, e);
        }
    }

    @Transactional(readOnly = true)
    public List<ChatHistoryResponse> list(UUID userId, int page, int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        return repository.findByUserIdOrderByCreatedAtDesc(userId, PageRequest.of(safePage, safeSize))
                .stream()
                .map(ChatHistoryResponse::from)
                .toList();
    }
}