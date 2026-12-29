package com.nexamind.ingestion.application.port.out;

import java.util.Optional;
import java.util.UUID;

public interface OutboxRepository {
    record Task(UUID id, UUID organizationId, UUID documentId, UUID jobId, String deleteKey) {}
    Optional<Task> lockNext();
    void complete(UUID id);
    void retry(UUID id);
}
