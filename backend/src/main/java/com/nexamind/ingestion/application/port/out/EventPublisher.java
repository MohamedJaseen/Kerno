package com.nexamind.ingestion.application.port.out;

import java.util.UUID;

public interface EventPublisher {
    record Ingestion(UUID organizationId, UUID documentId, UUID jobId) {}
    /** Return only after the durable broker confirms delivery. Duplicates are allowed. */
    void publish(Ingestion event);
}
