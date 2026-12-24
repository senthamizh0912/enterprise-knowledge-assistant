package com.example.knowledge_assistant.service;

import com.example.knowledge_assistant.dto.DocumentResponse;
import com.example.knowledge_assistant.dto.DocumentUploadResponse;
import com.example.knowledge_assistant.exception.BadRequestException;
import com.example.knowledge_assistant.exception.DocumentProcessingException;
import com.example.knowledge_assistant.exception.ResourceNotFoundException;
import com.example.knowledge_assistant.exception.UnauthorizedException;
import com.example.knowledge_assistant.model.Document;
import com.example.knowledge_assistant.model.DocumentStatus;
import com.example.knowledge_assistant.model.Role;
import com.example.knowledge_assistant.model.User;
import com.example.knowledge_assistant.repository.DocumentRepository;
import com.example.knowledge_assistant.repository.UserRepository;
import com.example.knowledge_assistant.security.AuthenticatedUser;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

@Service
@RequiredArgsConstructor
@Slf4j
public class DocumentService {

    private static final Set<String> ALLOWED_EXTENSIONS = Set.of("pdf", "txt", "md");
    private static final long MAX_FILE_SIZE_BYTES = 10L * 1024 * 1024;
    private static final int MAX_TITLE_LENGTH = 255;

    private final DocumentRepository documentRepository;
    private final UserRepository userRepository;
    private final DocumentIngestionService ingestionService;

    // Deliberately NOT @Transactional: ingestion calls the AI model and can be slow,
    // and we must be able to save the FAILED status even when ingestion throws.
    public DocumentUploadResponse upload(MultipartFile file, String title, String department,
                                         AuthenticatedUser caller) {
        String cleanTitle = title == null ? "" : title.trim();
        if (cleanTitle.isEmpty()) {
            throw new BadRequestException("Title is required");
        }
        if (cleanTitle.length() > MAX_TITLE_LENGTH) {
            throw new BadRequestException("Title must be at most 255 characters");
        }
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("File is required and must not be empty");
        }
        if (file.getSize() > MAX_FILE_SIZE_BYTES) {
            throw new BadRequestException("File is too large. Maximum allowed size is 10 MB");
        }

        String originalName = file.getOriginalFilename();
        if (originalName == null || originalName.isBlank()) {
            throw new BadRequestException("File must have a name");
        }
        // Keep only the file name, never a path someone typed in
        String fileName = StringUtils.getFilename(StringUtils.cleanPath(originalName));
        String extension = StringUtils.getFilenameExtension(fileName);
        if (extension == null || !ALLOWED_EXTENSIONS.contains(extension.toLowerCase(Locale.ROOT))) {
            throw new BadRequestException("Only PDF, TXT and Markdown (.md) files are allowed");
        }

        // The token can outlive the account, so make sure the user still exists
        User owner = userRepository.findById(caller.id())
                .orElseThrow(() -> new UnauthorizedException("User no longer exists"));

        Document document = new Document();
        document.setTitle(cleanTitle);
        document.setFileName(fileName);
        document.setFileType(extension.toLowerCase(Locale.ROOT));
        document.setFileSize(file.getSize());
        document.setStatus(DocumentStatus.PROCESSING);
        document.setDepartment(department == null || department.isBlank() ? null : department.trim());
        document.setUploadedBy(owner);

        Document saved = documentRepository.save(document);
        log.info("Document uploaded: id={}, owner={}, type={}, size={} bytes",
                saved.getId(), owner.getId(), saved.getFileType(), saved.getFileSize());

        int chunksCreated;
        try {
            chunksCreated = ingestionService.ingest(saved.getId(), owner.getId(), saved.getTitle(), file);
        } catch (RuntimeException e) {
            removePartialChunks(saved.getId());
            saved.setStatus(DocumentStatus.FAILED);
            documentRepository.save(saved);
            log.error("Ingestion failed for document {}", saved.getId(), e);

            if (e instanceof DocumentProcessingException) {
                // A problem with the file itself, so a 400 is the right answer
                throw new BadRequestException(e.getMessage());
            }
            throw e; // for example the AI model is not reachable
        }

        saved.setStatus(DocumentStatus.INGESTED);
        documentRepository.save(saved);

        return new DocumentUploadResponse(saved.getId(), saved.getTitle(), saved.getStatus(), chunksCreated);
    }

    @Transactional(readOnly = true)
    public List<DocumentResponse> listDocuments(AuthenticatedUser caller) {
        List<Document> documents = isAdmin(caller)
                ? documentRepository.findAllByOrderByCreatedAtDesc()
                : documentRepository.findByUploadedByIdOrderByCreatedAtDesc(caller.id());
        return documents.stream().map(DocumentResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public DocumentResponse getDocument(UUID id, AuthenticatedUser caller) {
        return DocumentResponse.from(findAccessibleOrThrow(id, caller));
    }

    @Transactional
    public void deleteDocument(UUID id, AuthenticatedUser caller) {
        Document document = findAccessibleOrThrow(id, caller);
        // Remove the vectors first so no orphaned chunks stay searchable
        ingestionService.deleteChunks(id);
        documentRepository.delete(document);
        log.info("Document deleted: id={}, by={}", id, caller.id());
    }

    // Some chunks may already be stored when ingestion stops midway. A problem while cleaning up
    // is only logged, so it does not hide the original reason.
    private void removePartialChunks(UUID documentId) {
        try {
            ingestionService.deleteChunks(documentId);
        } catch (RuntimeException e) {
            log.warn("Could not remove partial chunks of document {}", documentId, e);
        }
    }

    private boolean isAdmin(AuthenticatedUser caller) {
        return caller.role() == Role.ADMIN;
    }

    // Someone else's document looks exactly like one that doesn't exist (404, not 403),
    // so nobody can discover which ids exist
    private Document findAccessibleOrThrow(UUID id, AuthenticatedUser caller) {
        Optional<Document> found = isAdmin(caller)
                ? documentRepository.findById(id)
                : documentRepository.findByIdAndUploadedById(id, caller.id());
        return found.orElseThrow(() -> {
            log.warn("Document not found or not accessible: id={}, user={}", id, caller.id());
            return new ResourceNotFoundException("Document not found: " + id);
        });
    }
}