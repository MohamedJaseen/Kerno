package com.example.platform.document;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import com.example.platform.document.domain.Upload;

interface DocumentCatalog {
    record Entry(UUID id, UUID knowledgeBaseId, String filename, String mimeType, String checksum,
                 long sizeBytes, int version, String status, boolean shared, OffsetDateTime createdAt) {}
    void requireBase(UUID org, UUID base, boolean lock);
    void insert(UUID org, UUID actor, UUID base, UUID id, String key, Upload file);
    Entry find(UUID org, UUID id);
    List<Entry> list(UUID org, UUID base, int limit, long offset);
    List<UUID> ready(UUID org, UUID base);
    String key(UUID org, UUID id);
    void share(UUID org, UUID id, boolean shared);
    void enqueue(UUID org, UUID id);
    boolean resetFailed(UUID org, UUID id);
    void remove(UUID org, UUID id);
}
