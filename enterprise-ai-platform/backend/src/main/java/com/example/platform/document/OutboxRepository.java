package com.example.platform.document;

import java.util.Optional;
import java.util.UUID;

interface OutboxRepository {
    record Task(UUID id, UUID organizationId, UUID documentId, UUID jobId, String deleteKey) {}
    Optional<Task> lockNext();
    void complete(UUID id);
    void retry(UUID id);
}
