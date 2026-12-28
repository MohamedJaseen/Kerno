package com.example.platform.knowledge;

import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.platform.audit.AuditLogPort;
import com.example.platform.security.AuthorizationPolicy;
import com.example.platform.shared.ResourceUnavailable;
import com.example.platform.shared.Results;
import com.example.platform.user.CurrentUser;

@Service
@Transactional(readOnly = true)
class KnowledgeBaseService {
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
    public KnowledgeBaseView create(UUID organizationId, String name, String description) {
        UUID actor = current.requireId();
        access.requireAdmin(organizationId, actor);
        KnowledgeBaseView created = bases.save(new KnowledgeBase(organizationId, actor, name, description)).view();
        audit.record(organizationId, actor, "KNOWLEDGE_BASE_CREATED", "KNOWLEDGE_BASE", created.id());
        return created;
    }

    public Results<KnowledgeBaseView> list(UUID organizationId, Pageable page) {
        access.requireActiveMembership(organizationId, current.requireId());
        return Results.from(bases.findByOrganizationIdOrderByCreatedAtDescIdAsc(organizationId, page)
            .map(KnowledgeBase::view));
    }

    public KnowledgeBaseView get(UUID organizationId, UUID id) {
        access.requireActiveMembership(organizationId, current.requireId());
        return find(organizationId, id).view();
    }

    @Transactional
    public KnowledgeBaseView update(UUID organizationId, UUID id, String name, String description) {
        UUID actor = current.requireId();
        access.requireAdmin(organizationId, actor);
        KnowledgeBase base = find(organizationId, id);
        base.update(name, description);
        audit.record(organizationId, actor, "KNOWLEDGE_BASE_UPDATED", "KNOWLEDGE_BASE", id);
        return base.view();
    }

    @Transactional
    public void delete(UUID organizationId, UUID id) {
        UUID actor = current.requireId();
        access.requireAdmin(organizationId, actor);
        if (!bases.deleteEmpty(organizationId, id)) {
            throw new ResourceUnavailable();
        }
        audit.record(organizationId, actor, "KNOWLEDGE_BASE_DELETED", "KNOWLEDGE_BASE", id);
    }

    private KnowledgeBase find(UUID organizationId, UUID id) {
        return bases.findByOrganizationIdAndId(organizationId, id)
            .orElseThrow(ResourceUnavailable::new);
    }
}
