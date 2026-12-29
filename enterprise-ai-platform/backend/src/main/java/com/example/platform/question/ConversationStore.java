package com.example.platform.question;

import java.util.List;
import java.util.UUID;
import java.time.OffsetDateTime;
import com.example.platform.document.AuthorizedCorpus.Scope;

interface ConversationStore {
    record Message(UUID id, String role, String content, Boolean helpful, OffsetDateTime createdAt) {}
    UUID save(Scope scope, String question, RetrievalPort.Answer result);
    List<Message> history(Scope scope);
    boolean rate(Scope scope, UUID id, boolean helpful);
}
