package com.nexamind.document.application.port.in;

import java.util.List;
import java.util.UUID;

/** Returns the document versions readable by the current authenticated user. */
public interface AuthorizedCorpus {
    record Scope(UUID organizationId, UUID userId, UUID knowledgeBaseId, List<UUID> documentIds) {
        public Scope { documentIds = List.copyOf(documentIds); }
    }
    Scope authorize(UUID organizationId, UUID knowledgeBaseId);
}
