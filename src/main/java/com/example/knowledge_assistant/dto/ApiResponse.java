package com.example.knowledge_assistant.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

// Every successful response uses this same shape
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiResponse<T>(boolean success, String message, T data) {

    public static <T> ApiResponse<T> ok(String message, T data) {
        return new ApiResponse<>(true, message, data);
    }
}