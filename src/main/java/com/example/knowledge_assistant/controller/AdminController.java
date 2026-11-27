package com.example.knowledge_assistant.controller;

import com.example.knowledge_assistant.dto.ApiResponse;
import com.example.knowledge_assistant.dto.UserResponse;
import com.example.knowledge_assistant.service.UserService;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// Only ADMIN can reach /api/v1/admin/** (the rule is in SecurityConfig)
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
@Tag(name = "Admin")
public class AdminController {

    private final UserService userService;

    @GetMapping("/users")
    public ApiResponse<List<UserResponse>> listUsers() {
        return ApiResponse.ok("Users retrieved successfully", userService.listUsers());
    }
}