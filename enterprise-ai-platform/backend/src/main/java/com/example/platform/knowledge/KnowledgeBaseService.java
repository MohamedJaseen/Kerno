package com.example.platform.knowledge;

import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.example.platform.api.Results;
import com.example.platform.audit.AuditLog;
import com.example.platform.security.OrganizationAccessService;
import com.example.platform.user.CurrentUser;

@Service
@Transactional(readOnly = true)
class KnowledgeBaseService {
    private final KnowledgeBaseRepository bases;
    private final OrganizationAccessService access;
    private final CurrentUser current;
    private final AuditLog audit;

    KnowledgeBaseService(KnowledgeBaseRepository bases, OrganizationAccessService access,
                         CurrentUser current, AuditLog audit) {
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
        try {
            // The documents FK also protects against concurrent uploads.
            if (bases.deleteInOrganization(organizationId, id) == 0) {
                throw new AccessDeniedException("Knowledge base unavailable");
            }
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Knowledge base is not empty");
        }
        audit.record(organizationId, actor, "KNOWLEDGE_BASE_DELETED", "KNOWLEDGE_BASE", id);
    }

    private KnowledgeBase find(UUID organizationId, UUID id) {
        return bases.findByOrganizationIdAndId(organizationId, id)
            .orElseThrow(() -> new AccessDeniedException("Knowledge base unavailable"));
    }
}
