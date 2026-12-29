package com.nexamind.document.application.port.in;

import com.nexamind.document.domain.Entry;
import java.util.UUID;

public interface ManageDocuments {
    Entry upload(UUID org, UUID base, String filename, byte[] bytes);
    Entry share(UUID org, UUID id, boolean shared);
    Entry retry(UUID org, UUID id);
    void delete(UUID org, UUID id);
}
