package com.nexamind.document.application.port.out;

import com.nexamind.document.domain.Upload;
import java.util.UUID;

public interface DocumentWriter {
    void lockBase(UUID org, UUID base);
    void insert(UUID org, UUID actor, UUID base, UUID id, String key, Upload file);
    void share(UUID org, UUID id, boolean shared);
    void enqueue(UUID org, UUID id);
    boolean resetFailed(UUID org, UUID id);
    void remove(UUID org, UUID id);
}
