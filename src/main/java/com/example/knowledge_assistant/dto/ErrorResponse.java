package com.example.knowledge_assistant.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

// Every error response uses this same shape
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ErrorResponse(
        boolean success,
        String message,
        List<FieldErrorDetail> errors,
        Instant timestamp) {

    public static ErrorResponse of(String message) {
        return new ErrorResponse(false, message, null, Instant.now());
    }

    public static ErrorResponse of(String message, List<FieldErrorDetail> errors) {
        return new ErrorResponse(false, message, errors, Instant.now());
    }
}