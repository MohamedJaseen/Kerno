package com.example.platform.document;

import java.util.List;
import java.util.UUID;

/** Returns the document versions readable by the current authenticated user. */
public interface AuthorizedCorpus {
    record Scope(UUID organizationId, UUID userId, UUID knowledgeBaseId, List<UUID> documentIds) {}
    Scope authorize(UUID organizationId, UUID knowledgeBaseId);
}
