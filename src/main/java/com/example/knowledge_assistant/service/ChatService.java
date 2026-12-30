package com.example.knowledge_assistant.service;

import com.example.knowledge_assistant.ai.RagPromptBuilder;
import com.example.knowledge_assistant.dto.ChatRequest;
import com.example.knowledge_assistant.dto.ChatResponse;
import com.example.knowledge_assistant.dto.DocumentResponse;
import com.example.knowledge_assistant.model.DocumentStatus;
import com.example.knowledge_assistant.model.User;
import com.example.knowledge_assistant.repository.UserRepository;
import com.example.knowledge_assistant.util.AiLimit;
import com.example.knowledge_assistant.util.SmallTalk;
import java.util.Optional;
import com.example.knowledge_assistant.dto.SourceResponse;
import com.example.knowledge_assistant.security.AuthenticatedUser;
import com.example.knowledge_assistant.util.InputSanitizer;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.document.Document;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;
import com.example.knowledge_assistant.util.SourceSelector;
@Slf4j
@Service
@RequiredArgsConstructor
public class ChatService {

    private static final String NOT_FOUND_MARKER = "could not find this information";

    private final RetrievalService retrievalService;
    private final RagPromptBuilder promptBuilder;
    private final ChatClient chatClient;
    private final DocumentService documentService;
    private final ChatHistoryService historyService;
    private final UserRepository userRepository;

    public ChatResponse ask(ChatRequest request, AuthenticatedUser caller) {
        long start = System.nanoTime();
        String question = InputSanitizer.clean(request.question());
        UUID documentId = request.documentId();

        if (documentId != null) {
            // Throws a 404 if the document is missing or belongs to someone else
            documentService.getDocument(documentId, caller);
        }

        Optional<String> ready = readyReply(question, documentId, caller);
        if (ready.isPresent()) {
            return new ChatResponse(ready.get(), List.of());
        }

        String previous = InputSanitizer.clean(request.previousQuestion());
        List<Document> chunks = findChunks(question, previous, caller, documentId);
        if (chunks.isEmpty()) {
            log.info("Chat: no relevant chunks, user={}", caller.id());
            ChatResponse notFound = new ChatResponse(RagPromptBuilder.NOT_FOUND_ANSWER, List.of());
            historyService.record(caller.id(), documentId, question, notFound);
            return notFound;
        }

        String answer = chatClient.prompt(buildPrompt(chunks, question, previous)).call().content();
        if (answer == null || answer.isBlank()) {
            answer = RagPromptBuilder.NOT_FOUND_ANSWER;
        }

        ChatResponse response = new ChatResponse(answer.trim(), sourcesFor(answer, chunks));
        historyService.record(caller.id(), documentId, question, response);

        log.info("Chat answered: user={}, chunks={}, ms={}",
                caller.id(), chunks.size(), (System.nanoTime() - start) / 1_000_000);
        return response;
    }

    /**
     * Same flow as ask(), but the answer is sent piece by piece.
     * Everything that can fail normally (access check, search) runs BEFORE the stream starts,
     * so those errors still come back as ordinary JSON errors.
     */
    public Flux<ServerSentEvent<Object>> askStream(ChatRequest request, AuthenticatedUser caller) {
        String question = InputSanitizer.clean(request.question());
        UUID documentId = request.documentId();

        if (documentId != null) {
            documentService.getDocument(documentId, caller);
        }

        Optional<String> ready = readyReply(question, documentId, caller);
        if (ready.isPresent()) {
            return fixedStream(ready.get());
        }

        String previous = InputSanitizer.clean(request.previousQuestion());
        List<Document> chunks = findChunks(question, previous, caller, documentId);
        if (chunks.isEmpty()) {
            log.info("Chat stream: no relevant chunks, user={}", caller.id());
            historyService.record(caller.id(), documentId, question,
                    new ChatResponse(RagPromptBuilder.NOT_FOUND_ANSWER, List.of()));
            return fixedStream(RagPromptBuilder.NOT_FOUND_ANSWER);
        }

        // Collects the pieces as they pass, so the full answer can be saved at the end
        StringBuilder collected = new StringBuilder();

        Flux<ServerSentEvent<Object>> tokens = chatClient.prompt(buildPrompt(chunks, question, previous))
                .stream()
                .content()
                .doOnNext(token -> collected.append(token))
                .map(token -> sse("token", token));

        // Runs only after the last token. subscribeOn moves the blocking database save
        // off the thread that receives model output.
        Flux<ServerSentEvent<Object>> ending = Flux.defer(() -> {
            String answer = collected.toString().trim();
            if (answer.isEmpty()) {
                answer = RagPromptBuilder.NOT_FOUND_ANSWER;
            }
            List<SourceResponse> sources = sourcesFor(answer, chunks);
            historyService.record(caller.id(), documentId, question, new ChatResponse(answer, sources));
            return Flux.just(sse("sources", sources), sse("done", "done"));
        }).subscribeOn(Schedulers.boundedElastic());

        return tokens.concatWith(ending)
                .onErrorResume(e -> {
                    log.error("Streaming chat failed for user {}", caller.id(), e);
                    return Flux.just(sse("error", AiLimit.isReached(e)
                            ? AiLimit.MESSAGE
                            : "Could not generate an answer. Please try again."));
                });
    }

    /** A reply that needs no search and no AI call, which also saves free quota. */
    private Optional<String> readyReply(String question, UUID documentId, AuthenticatedUser caller) {
        Optional<String> smallTalk = SmallTalk.reply(question);
        if (smallTalk.isPresent()) {
            return smallTalk;
        }
        if (SmallTalk.asksForOwnName(question)) {
            return Optional.of(nameReply(caller));
        }

        List<DocumentResponse> documents = documentId == null
                ? documentService.listDocuments(caller)
                : List.of(documentService.getDocument(documentId, caller));

        if (documents.stream().anyMatch(d -> d.status() == DocumentStatus.INGESTED)) {
            return Optional.empty();
        }
        if (documents.isEmpty()) {
            return Optional.of("You have no documents yet. Upload one, or try the sample document, then ask again.");
        }
        if (documents.stream().anyMatch(d -> d.status() != DocumentStatus.FAILED)) {
            return Optional.of("Your document is still processing. Please ask again in a moment.");
        }
        return Optional.of("Your document could not be processed. Please delete it and upload it again.");
    }

    // Looked up by the logged-in user's id, so nobody can ask for another person's name
    private String nameReply(AuthenticatedUser caller) {
        return userRepository.findById(caller.id())
                .map(User::getFullName)
                .filter(name -> !name.isBlank())
                .map(name -> "You are signed in as " + name + ".")
                .orElse("Your account has no name saved.");
    }

    private Flux<ServerSentEvent<Object>> fixedStream(String answer) {
        return Flux.just(sse("token", answer), sse("sources", List.of()), sse("done", "done"));
    }

    private List<Document> findChunks(String question, String previous,
                                      AuthenticatedUser caller, UUID documentId) {
        return previous.isEmpty()
                ? retrievalService.search(question, caller, documentId)
                : retrievalService.searchFollowUp(question, previous, caller, documentId);
    }

    // Message objects (not template strings), so curly braces in documents cannot break the call
    private Prompt buildPrompt(List<Document> chunks, String question, String previous) {
        return new Prompt(List.of(
                new SystemMessage(promptBuilder.buildSystemPrompt()),
                new UserMessage(promptBuilder.buildUserPrompt(chunks, question, previous))));
    }

    // If the model said it found nothing, do not attach sources that were not used
    private List<SourceResponse> sourcesFor(String answer, List<Document> chunks) {
        if (answer.toLowerCase(Locale.ROOT).contains(NOT_FOUND_MARKER)) {
            log.warn("Model said 'not found' although {} chunks were retrieved", chunks.size());
            return List.of();
        }
        return toSources(SourceSelector.select(answer, chunks));
    }

    private List<SourceResponse> toSources(List<Document> chunks) {
        return chunks.stream().map(chunk -> {
            Map<String, Object> meta = chunk.getMetadata();
            return new SourceResponse(
                    String.valueOf(meta.get("documentId")),
                    String.valueOf(meta.get("title")),
                    toInt(meta.get("pageNumber")),
                    toInt(meta.get("chunkIndex")),
                    chunk.getText());
        }).toList();
    }

    private Integer toInt(Object value) {
        return value instanceof Number number ? number.intValue() : null;
    }

    private static ServerSentEvent<Object> sse(String event, Object data) {
        return ServerSentEvent.<Object>builder().event(event).data(data).build();
    }
}