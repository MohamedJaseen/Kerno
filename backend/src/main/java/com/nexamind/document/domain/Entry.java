package com.nexamind.document.domain;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Metadata of one readable document version. Never includes the private storage key. */
public record Entry(UUID id, UUID knowledgeBaseId, String filename, String mimeType, String checksum,
                    long sizeBytes, int version, String status, boolean shared, OffsetDateTime createdAt) {}
