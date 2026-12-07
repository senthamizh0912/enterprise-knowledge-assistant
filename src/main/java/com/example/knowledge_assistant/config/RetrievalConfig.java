package com.example.knowledge_assistant.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

// Reads app.retrieval.* from application.yml or command-line arguments.
// The values below are the defaults when nothing is set.
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "app.retrieval")
public class RetrievalConfig {
    private int topK = 5;
    private double similarityThreshold = 0.45;
}