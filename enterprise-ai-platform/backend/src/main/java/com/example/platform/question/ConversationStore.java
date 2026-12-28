package com.example.platform.question;

import java.util.List;
import java.util.UUID;
import java.time.OffsetDateTime;
import com.example.platform.document.AuthorizedCorpus.Scope;

interface ConversationStore {
    record Message(UUID id, String role, String content, Boolean helpful, OffsetDateTime createdAt) {}
    record Usage(long questions, long inputTokens, long outputTokens, double estimatedCost) {}
    UUID save(Scope scope, String question, RetrievalPort.Answer result);
    List<Message> history(Scope scope);
    boolean rate(Scope scope, UUID id, boolean helpful);
    Usage usage();
}
