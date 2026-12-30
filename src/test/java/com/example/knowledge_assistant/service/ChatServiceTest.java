package com.example.knowledge_assistant.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.example.knowledge_assistant.ai.RagPromptBuilder;
import com.example.knowledge_assistant.dto.ChatRequest;
import com.example.knowledge_assistant.dto.ChatResponse;
import com.example.knowledge_assistant.dto.DocumentResponse;
import com.example.knowledge_assistant.model.DocumentStatus;
import com.example.knowledge_assistant.model.Role;
import com.example.knowledge_assistant.model.User;
import com.example.knowledge_assistant.repository.UserRepository;
import com.example.knowledge_assistant.security.AuthenticatedUser;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.document.Document;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

class ChatServiceTest {

    private final RetrievalService retrievalService = mock(RetrievalService.class);
    private final ChatClient chatClient = mock(ChatClient.class, RETURNS_DEEP_STUBS);
    private final DocumentService documentService = mock(DocumentService.class);
    private final ChatHistoryService historyService = mock(ChatHistoryService.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final ChatService service = new ChatService(
            retrievalService, new RagPromptBuilder(), chatClient, documentService, historyService,
            userRepository);

    private final AuthenticatedUser caller =
            new AuthenticatedUser(UUID.randomUUID(), "u@example.com", Role.USER);

    @BeforeEach
    void callerHasOneReadyDocument() {
        when(documentService.listDocuments(caller))
                .thenReturn(List.of(documentWith(DocumentStatus.INGESTED)));
    }

    private DocumentResponse documentWith(DocumentStatus status) {
        // A real record, not a mock: setting up a mock inside when(...) confuses Mockito
        return new DocumentResponse(UUID.randomUUID(), "Refund Policy", "refund.txt", "txt",
                100L, status, null, Instant.now());
    }

    @Test
    void greetingIsAnsweredWithoutSearchingOrCallingTheModel() {
        ChatResponse response = service.ask(new ChatRequest("Hi!", null, null), caller);

        assertTrue(response.answer().startsWith("Hello"));
        verifyNoInteractions(retrievalService, chatClient, historyService);
    }

    @Test
    void tellsTheCallerTheirOwnAccountName() {
        User user = mock(User.class);
        when(user.getFullName()).thenReturn("Asha");
        when(userRepository.findById(caller.id())).thenReturn(Optional.of(user));

        ChatResponse response = service.ask(new ChatRequest("say my name", null, null), caller);

        assertEquals("You are signed in as Asha.", response.answer());
        verifyNoInteractions(retrievalService, chatClient);
    }

    @Test
    void asksForAnUploadWhenThereAreNoDocuments() {
        when(documentService.listDocuments(caller)).thenReturn(List.of());

        ChatResponse response = service.ask(new ChatRequest("What is the refund policy?", null, null), caller);

        assertTrue(response.answer().startsWith("You have no documents"));
        verifyNoInteractions(retrievalService, chatClient);
    }

    @Test
    void saysSoWhenTheDocumentIsStillProcessing() {
        DocumentResponse processing = documentWith(DocumentStatus.PROCESSING);
        when(documentService.listDocuments(caller)).thenReturn(List.of(processing));

        ChatResponse response = service.ask(new ChatRequest("What is the refund policy?", null, null), caller);

        assertTrue(response.answer().contains("still processing"));
        verifyNoInteractions(retrievalService, chatClient);
    }

    private Document refundChunk() {
        return new Document("Damaged products get a full refund within 30 days.",
                Map.of("documentId", "doc-1", "title", "Refund Policy", "pageNumber", 1, "chunkIndex", 0));
    }

    private List<String> eventNames(List<ServerSentEvent<Object>> events) {
        return events.stream().map(ServerSentEvent::event).toList();
    }

    @Test
    void returnsNotFoundWithoutCallingModelWhenNothingIsRetrieved() {
        when(retrievalService.search(anyString(), any(AuthenticatedUser.class), isNull()))
                .thenReturn(List.of());

        ChatResponse response = service.ask(new ChatRequest("What is the refund policy?", null, null), caller);

        assertEquals(RagPromptBuilder.NOT_FOUND_ANSWER, response.answer());
        assertTrue(response.sources().isEmpty());
        verifyNoInteractions(chatClient);
        verify(historyService).record(caller.id(), null, "What is the refund policy?", response);
    }

    @Test
    void returnsModelAnswerWithSourcesFromChunkMetadata() {
        when(retrievalService.search(anyString(), any(AuthenticatedUser.class), isNull()))
                .thenReturn(List.of(refundChunk()));
        when(chatClient.prompt(any(Prompt.class)).call().content())
                .thenReturn("Full refund within 30 days of delivery.");

        ChatResponse response = service.ask(new ChatRequest("Refund for damaged products?", null, null), caller);

        assertEquals("Full refund within 30 days of delivery.", response.answer());
        assertEquals(1, response.sources().size());
        assertEquals("Refund Policy", response.sources().get(0).documentTitle());
        assertEquals(1, response.sources().get(0).page());
        verify(historyService).record(caller.id(), null, "Refund for damaged products?", response);
    }

    @Test
    void streamSendsTokensThenSourcesThenDoneAndSavesFullAnswer() {
        when(retrievalService.search(anyString(), any(AuthenticatedUser.class), isNull()))
                .thenReturn(List.of(refundChunk()));
        when(chatClient.prompt(any(Prompt.class)).stream().content())
                .thenReturn(Flux.just("Customer ", "pays."));

        List<ServerSentEvent<Object>> events =
                service.askStream(new ChatRequest("Who pays?", null, null), caller).collectList().block();

        assertEquals(List.of("token", "token", "sources", "done"), eventNames(events));
        ArgumentCaptor<ChatResponse> saved = ArgumentCaptor.forClass(ChatResponse.class);
        verify(historyService).record(eq(caller.id()), isNull(), eq("Who pays?"), saved.capture());
        assertEquals("Customer pays.", saved.getValue().answer());
        assertEquals(1, saved.getValue().sources().size());
    }

    @Test
    void streamWithNothingRetrievedSendsNotFoundWithoutCallingModel() {
        when(retrievalService.search(anyString(), any(AuthenticatedUser.class), isNull()))
                .thenReturn(List.of());

        List<ServerSentEvent<Object>> events =
                service.askStream(new ChatRequest("Who won the cricket world cup?", null, null), caller)
                        .collectList().block();

        assertEquals(List.of("token", "sources", "done"), eventNames(events));
        assertEquals(RagPromptBuilder.NOT_FOUND_ANSWER, events.get(0).data());
        verifyNoInteractions(chatClient);
    }

    @Test
    void streamTurnsModelFailureIntoErrorEventAndSavesNothing() {
        when(retrievalService.search(anyString(), any(AuthenticatedUser.class), isNull()))
                .thenReturn(List.of(refundChunk()));
        when(chatClient.prompt(any(Prompt.class)).stream().content())
                .thenReturn(Flux.<String>error(new RuntimeException("boom")));

        List<ServerSentEvent<Object>> events =
                service.askStream(new ChatRequest("Who pays?", null, null), caller).collectList().block();

        assertEquals(List.of("error"), eventNames(events));
        verifyNoInteractions(historyService);
    }

    @Test
    void followUpSearchesWithEarlierQuestionAndReturnsPassageText() {
        when(retrievalService.searchFollowUp(anyString(), anyString(), any(AuthenticatedUser.class), isNull()))
                .thenReturn(List.of(refundChunk()));
        when(chatClient.prompt(any(Prompt.class)).call().content()).thenReturn("Within 30 days.");

        ChatResponse response = service.ask(
                new ChatRequest("And for damaged ones?", null, "What is the refund time?"), caller);

        verify(retrievalService).searchFollowUp(
                "And for damaged ones?", "What is the refund time?", caller, null);
        assertEquals(refundChunk().getText(), response.sources().get(0).text());
    }
}
