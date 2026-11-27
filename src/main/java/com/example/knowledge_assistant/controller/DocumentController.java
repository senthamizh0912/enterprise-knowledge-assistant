package com.example.knowledge_assistant.controller;

import com.example.knowledge_assistant.dto.ApiResponse;
import com.example.knowledge_assistant.dto.DocumentResponse;
import com.example.knowledge_assistant.dto.DocumentUploadResponse;
import com.example.knowledge_assistant.security.AuthenticatedUser;
import com.example.knowledge_assistant.service.DocumentService;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/documents")
@RequiredArgsConstructor
@Tag(name = "Documents")
public class DocumentController {

    private final DocumentService documentService;

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<DocumentUploadResponse>> upload(
            @RequestParam("file") MultipartFile file,
            @RequestParam("title") String title,
            @RequestParam(value = "department", required = false) String department,
            @AuthenticationPrincipal AuthenticatedUser caller) {

        DocumentUploadResponse response = documentService.upload(file, title, department, caller);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Document uploaded successfully", response));
    }

    @GetMapping
    public ApiResponse<List<DocumentResponse>> list(@AuthenticationPrincipal AuthenticatedUser caller) {
        return ApiResponse.ok("Documents retrieved successfully", documentService.listDocuments(caller));
    }

    @GetMapping("/{id}")
    public ApiResponse<DocumentResponse> get(@PathVariable UUID id,
                                             @AuthenticationPrincipal AuthenticatedUser caller) {
        return ApiResponse.ok("Document retrieved successfully", documentService.getDocument(id, caller));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable UUID id,
                                    @AuthenticationPrincipal AuthenticatedUser caller) {
        documentService.deleteDocument(id, caller);
        return ApiResponse.ok("Document deleted successfully", null);
    }
}