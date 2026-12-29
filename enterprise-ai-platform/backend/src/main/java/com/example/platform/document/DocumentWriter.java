package com.example.platform.document;

import java.util.UUID;
import com.example.platform.document.domain.Upload;

interface DocumentWriter {
    void lockBase(UUID org, UUID base);
    void insert(UUID org, UUID actor, UUID base, UUID id, String key, Upload file);
    void share(UUID org, UUID id, boolean shared);
    void enqueue(UUID org, UUID id);
    boolean resetFailed(UUID org, UUID id);
    void remove(UUID org, UUID id);
}
