package com.nexamind.retrieval.domain;

import java.util.List;
import java.util.UUID;

public record Answer(String answer, List<Citation> citations, String model, int inputTokens, int outputTokens) {
    public static final String UNAVAILABLE = "I could not find sufficient information in the uploaded documents.";
    public record Citation(UUID documentId, UUID chunkId, int page, String quote, double score, String documentName) {}

    public Answer {
        citations = List.copyOf(citations);
        // An upstream response with no evidence may never supply free-form answer text.
        if (citations.isEmpty()) answer = UNAVAILABLE;
    }
}
