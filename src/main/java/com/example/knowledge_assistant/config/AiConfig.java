package com.example.knowledge_assistant.config;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AiConfig {

    // Spring AI provides the Builder already wired to the Ollama chat model.
    // Keeping this one bean is what makes the app provider-agnostic: change the starter
    // and the model settings, and nothing else in the code changes.
    @Bean
    public ChatClient chatClient(ChatClient.Builder builder) {
        return builder.build();
    }
}