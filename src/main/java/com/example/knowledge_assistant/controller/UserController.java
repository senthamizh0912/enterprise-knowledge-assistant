package com.example.knowledge_assistant.controller;

import com.example.knowledge_assistant.dto.ApiResponse;
import com.example.knowledge_assistant.dto.UserResponse;
import com.example.knowledge_assistant.security.AuthenticatedUser;
import com.example.knowledge_assistant.service.UserService;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
@Tag(name = "Users")
public class UserController {

    private final UserService userService;

    @GetMapping("/me")
    public ApiResponse<UserResponse> me(@AuthenticationPrincipal AuthenticatedUser caller) {
        return ApiResponse.ok("Current user retrieved successfully",
                userService.getCurrentUser(caller.id()));
    }
}