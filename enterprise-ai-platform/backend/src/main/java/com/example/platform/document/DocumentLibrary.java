package com.example.platform.document;

import java.util.UUID;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import com.example.platform.audit.AuditLogPort;
import com.example.platform.document.DocumentCatalog.Entry;
import com.example.platform.document.domain.Upload;
import com.example.platform.security.AuthorizationPolicy;
import com.example.platform.shared.Conflict;
import com.example.platform.shared.Results;
import com.example.platform.user.CurrentUser;

@Service
@ConditionalOnProperty(name = "nexamind.pipeline.enabled", havingValue = "true")
@Transactional(readOnly = true)
class DocumentLibrary implements AuthorizedCorpus {
    record Download(Entry entry, byte[] bytes) {}
    private final CurrentUser current;
    private final AuthorizationPolicy access;
    private final DocumentCatalog documents;
    private final ObjectStoragePort storage;
    private final AuditLogPort audit;

    DocumentLibrary(CurrentUser current, AuthorizationPolicy access, DocumentCatalog documents,
                    ObjectStoragePort storage, AuditLogPort audit) {
        this.current = current;
        this.access = access;
        this.documents = documents;
        this.storage = storage;
        this.audit = audit;
    }

    @Override
    public Scope authorize(UUID org, UUID base) {
        UUID actor = current.requireId();
        access.requireActiveMembership(org, actor);
        documents.requireBase(org, base, false);
        return new Scope(org, actor, base, documents.ready(org, base));
    }

    @Transactional
    public Entry upload(UUID org, UUID base, String filename, byte[] bytes) {
        UUID actor = current.requireId();
        access.requireAdmin(org, actor);
        Upload file = Upload.validate(filename, bytes);
        documents.requireBase(org, base, true);
        UUID id = UUID.randomUUID();
        String key = org + "/" + base + "/" + id;
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) storage.delete(key);
            }
        });
        storage.put(key, bytes, file.mediaType());
        documents.insert(org, actor, base, id, key, file);
        documents.enqueue(org, id);
        audit.record(org, actor, "DOCUMENT_UPLOADED", "DOCUMENT", id);
        return documents.find(org, id);
    }

    public Results<Entry> list(UUID org, UUID base, Pageable page) {
        access.requireActiveMembership(org, current.requireId());
        documents.requireBase(org, base, false);
        int size = page.getPageSize();
        var rows = documents.list(org, base, size + 1, page.getOffset());
        return new Results<>(rows.subList(0, Math.min(size, rows.size())), page.getPageNumber(), size, rows.size() > size);
    }

    public Entry get(UUID org, UUID id) {
        access.requireActiveMembership(org, current.requireId());
        return documents.find(org, id);
    }

    @Transactional
    public Download download(UUID org, UUID id) {
        Entry entry = get(org, id);
        byte[] original = storage.get(documents.key(org, id));
        audit.record(org, current.requireId(), "DOCUMENT_DOWNLOADED", "DOCUMENT", id);
        return new Download(entry, original);
    }

    @Transactional
    public Entry share(UUID org, UUID id, boolean shared) {
        UUID actor = current.requireId();
        access.requireAdmin(org, actor);
        documents.find(org, id);
        documents.share(org, id, shared);
        audit.record(org, actor, shared ? "DOCUMENT_SHARED" : "DOCUMENT_RESTRICTED", "DOCUMENT", id);
        return documents.find(org, id);
    }

    @Transactional
    public Entry retry(UUID org, UUID id) {
        UUID actor = current.requireId();
        access.requireAdmin(org, actor);
        documents.find(org, id);
        if (!documents.resetFailed(org, id)) throw new Conflict("Only failed ingestions can be retried");
        documents.enqueue(org, id);
        audit.record(org, actor, "INGESTION_RETRIED", "DOCUMENT", id);
        return documents.find(org, id);
    }

    @Transactional
    public void delete(UUID org, UUID id) {
        UUID actor = current.requireId();
        access.requireAdmin(org, actor);
        documents.remove(org, id);
        audit.record(org, actor, "DOCUMENT_DELETED", "DOCUMENT", id);
    }
}
