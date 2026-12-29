package com.example.platform.document;

import java.util.UUID;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.example.platform.audit.AuditLogPort;
import com.example.platform.document.DocumentReader.Entry;
import com.example.platform.document.domain.Upload;
import com.example.platform.security.AuthorizationPolicy;
import com.example.platform.shared.Conflict;
import com.example.platform.user.CurrentUser;

@Service
@ConditionalOnProperty(name = "nexamind.pipeline.enabled", havingValue = "true")
@Transactional
class DocumentLibrary {
    private final CurrentUser current;
    private final AuthorizationPolicy access;
    private final DocumentReader reader;
    private final DocumentWriter documents;
    private final OriginalUpload storage;
    private final AuditLogPort audit;

    DocumentLibrary(CurrentUser current, AuthorizationPolicy access, DocumentReader reader,
                    DocumentWriter documents, OriginalUpload storage, AuditLogPort audit) {
        this.current = current;
        this.access = access;
        this.reader = reader;
        this.documents = documents;
        this.storage = storage;
        this.audit = audit;
    }

    public Entry upload(UUID org, UUID base, String filename, byte[] bytes) {
        UUID actor = current.requireId();
        access.requireAdmin(org, actor);
        Upload file = Upload.validate(filename, bytes);
        documents.lockBase(org, base);
        UUID id = UUID.randomUUID();
        String key = org + "/" + base + "/" + id;
        storage.stage(key, file);
        documents.insert(org, actor, base, id, key, file);
        documents.enqueue(org, id);
        audit.record(org, actor, "DOCUMENT_UPLOADED", "DOCUMENT", id);
        return reader.find(org, id);
    }

    public Entry share(UUID org, UUID id, boolean shared) {
        UUID actor = current.requireId();
        access.requireAdmin(org, actor);
        reader.find(org, id);
        documents.share(org, id, shared);
        audit.record(org, actor, shared ? "DOCUMENT_SHARED" : "DOCUMENT_RESTRICTED", "DOCUMENT", id);
        return reader.find(org, id);
    }

    public Entry retry(UUID org, UUID id) {
        UUID actor = current.requireId();
        access.requireAdmin(org, actor);
        reader.find(org, id);
        if (!documents.resetFailed(org, id)) throw new Conflict("Only failed ingestions can be retried");
        documents.enqueue(org, id);
        audit.record(org, actor, "INGESTION_RETRIED", "DOCUMENT", id);
        return reader.find(org, id);
    }

    public void delete(UUID org, UUID id) {
        UUID actor = current.requireId();
        access.requireAdmin(org, actor);
        documents.remove(org, id);
        audit.record(org, actor, "DOCUMENT_DELETED", "DOCUMENT", id);
    }
}
