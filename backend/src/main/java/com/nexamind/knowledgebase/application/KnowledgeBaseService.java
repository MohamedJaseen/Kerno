package com.nexamind.knowledgebase.application;

import com.nexamind.audit.application.port.out.AuditLogPort;
import com.nexamind.authorization.application.port.in.AuthorizationPolicy;
import com.nexamind.identity.application.port.in.CurrentUser;
import com.nexamind.knowledgebase.application.port.in.KnowledgeBases;
import com.nexamind.knowledgebase.application.port.out.KnowledgeBaseRepository;
import com.nexamind.knowledgebase.domain.KnowledgeBaseView;
import com.nexamind.shared.ResourceUnavailable;
import com.nexamind.shared.Results;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
class KnowledgeBaseService implements KnowledgeBases {
    private final KnowledgeBaseRepository bases;
    private final AuthorizationPolicy access;
    private final CurrentUser current;
    private final AuditLogPort audit;

    KnowledgeBaseService(KnowledgeBaseRepository bases, AuthorizationPolicy access,
                         CurrentUser current, AuditLogPort audit) {
        this.bases = bases;
        this.access = access;
        this.current = current;
        this.audit = audit;
    }

    @Transactional
    @Override
    public KnowledgeBaseView create(UUID organizationId, String name, String description) {
        UUID actor = current.requireId();
        access.requireAdmin(organizationId, actor);
        KnowledgeBaseView created = bases.create(organizationId, actor, name, description);
        audit.record(organizationId, actor, "KNOWLEDGE_BASE_CREATED", "KNOWLEDGE_BASE", created.id());
        return created;
    }

    @Override
    public Results<KnowledgeBaseView> list(UUID organizationId, Pageable page) {
        access.requireActiveMembership(organizationId, current.requireId());
        return Results.from(bases.list(organizationId, page));
    }

    @Override
    public KnowledgeBaseView get(UUID organizationId, UUID id) {
        access.requireActiveMembership(organizationId, current.requireId());
        return bases.find(organizationId, id).orElseThrow(ResourceUnavailable::new);
    }

    @Transactional
    @Override
    public KnowledgeBaseView update(UUID organizationId, UUID id, String name, String description) {
        UUID actor = current.requireId();
        access.requireAdmin(organizationId, actor);
        KnowledgeBaseView base = bases.update(organizationId, id, name, description)
            .orElseThrow(ResourceUnavailable::new);
        audit.record(organizationId, actor, "KNOWLEDGE_BASE_UPDATED", "KNOWLEDGE_BASE", id);
        return base;
    }

    @Transactional
    @Override
    public void delete(UUID organizationId, UUID id) {
        UUID actor = current.requireId();
        access.requireAdmin(organizationId, actor);
        if (!bases.deleteEmpty(organizationId, id)) {
            throw new ResourceUnavailable();
        }
        audit.record(organizationId, actor, "KNOWLEDGE_BASE_DELETED", "KNOWLEDGE_BASE", id);
    }

}
