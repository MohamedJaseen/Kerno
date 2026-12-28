package com.example.platform.document;

import java.util.UUID;

interface EventPublisher {
    record Ingestion(UUID organizationId, UUID documentId, UUID jobId) {}
    /** Return only after the durable broker confirms delivery. Duplicates are allowed. */
    void publish(Ingestion event);
}
