package com.nexamind.document.application;

import com.nexamind.audit.application.port.out.AuditLogPort;
import com.nexamind.authorization.application.port.in.AuthorizationPolicy;
import com.nexamind.document.application.port.in.AuthorizedCorpus;
import com.nexamind.document.application.port.in.ReadDocuments;
import com.nexamind.document.domain.Entry;
import com.nexamind.document.application.port.out.DocumentReader;
import com.nexamind.document.application.port.out.OriginalReader;
import com.nexamind.identity.application.port.in.CurrentUser;
import com.nexamind.shared.Results;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@ConditionalOnProperty(name = "nexamind.pipeline.enabled", havingValue = "true")
@Transactional(readOnly = true)
class DocumentQueries implements ReadDocuments, AuthorizedCorpus {
    private final CurrentUser current;
    private final AuthorizationPolicy access;
    private final DocumentReader documents;
    private final OriginalReader storage;
    private final AuditLogPort audit;

    DocumentQueries(CurrentUser current, AuthorizationPolicy access, DocumentReader documents,
                    OriginalReader storage, AuditLogPort audit) {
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
        documents.requireBase(org, base);
        return new Scope(org, actor, base, documents.ready(org, base));
    }

    @Override
    public Results<Entry> list(UUID org, UUID base, Pageable page) {
        access.requireActiveMembership(org, current.requireId());
        documents.requireBase(org, base);
        int size = page.getPageSize();
        var rows = documents.list(org, base, size + 1, page.getOffset());
        return new Results<>(rows.subList(0, Math.min(size, rows.size())), page.getPageNumber(), size, rows.size() > size);
    }

    @Override
    public Entry get(UUID org, UUID id) {
        access.requireActiveMembership(org, current.requireId());
        return documents.find(org, id);
    }

    @Transactional
    @Override
    public Download download(UUID org, UUID id) {
        Entry entry = get(org, id);
        byte[] original = storage.get(documents.key(org, id));
        audit.record(org, current.requireId(), "DOCUMENT_DOWNLOADED", "DOCUMENT", id);
        return new Download(entry, original);
    }
}
