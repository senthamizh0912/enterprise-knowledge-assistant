package com.example.knowledge_assistant.security;

/** What we trust from a checked Google ID token. subject is Google's permanent id for the person. */
public record GoogleUser(String subject, String email, String fullName) {}
