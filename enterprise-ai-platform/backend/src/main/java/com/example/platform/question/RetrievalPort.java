package com.example.platform.question;

import java.util.List;
import java.util.UUID;
import com.example.platform.document.AuthorizedCorpus.Scope;

interface RetrievalPort {
    record Query(Scope scope, String question) {}
    record Citation(UUID documentId, UUID chunkId, int page, String quote, double score) {}
    record Answer(String answer, List<Citation> citations, String model, int inputTokens, int outputTokens) {}
    class RateLimited extends RuntimeException {}

    Answer ask(Query query);
}
