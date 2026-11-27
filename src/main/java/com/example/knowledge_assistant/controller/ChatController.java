package com.example.knowledge_assistant.controller;

import com.example.knowledge_assistant.dto.ApiResponse;
import com.example.knowledge_assistant.dto.ChatHistoryResponse;
import com.example.knowledge_assistant.dto.ChatRequest;
import com.example.knowledge_assistant.dto.ChatResponse;
import com.example.knowledge_assistant.security.AuthenticatedUser;
import com.example.knowledge_assistant.service.ChatHistoryService;
import com.example.knowledge_assistant.service.ChatService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

@RestController
@RequestMapping("/api/v1/chat")
@RequiredArgsConstructor
@Tag(name = "Chat")
public class ChatController {

    private final ChatService chatService;
    private final ChatHistoryService historyService;

    @PostMapping
    public ApiResponse<ChatResponse> ask(@Valid @RequestBody ChatRequest request,
                                         @AuthenticationPrincipal AuthenticatedUser caller) {
        return ApiResponse.ok("Answer generated successfully", chatService.ask(request, caller));
    }

    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<Object>> stream(@Valid @RequestBody ChatRequest request,
                                                @AuthenticationPrincipal AuthenticatedUser caller) {
        return chatService.askStream(request, caller);
    }

    @GetMapping("/history")
    public ApiResponse<List<ChatHistoryResponse>> history(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal AuthenticatedUser caller) {
        return ApiResponse.ok("Chat history retrieved successfully",
                historyService.list(caller.id(), page, size));
    }
}