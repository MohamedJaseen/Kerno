package com.example.platform.organization;

import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.example.platform.api.Results;
import com.example.platform.audit.AuditLog;
import com.example.platform.membership.OrganizationMember;
import com.example.platform.membership.OrganizationMemberRepository;
import com.example.platform.security.OrganizationAccessService;
import com.example.platform.user.CurrentUser;

@Service
@Transactional(readOnly = true)
class OrganizationService {
    private final OrganizationRepository organizations;
    private final OrganizationMemberRepository members;
    private final OrganizationAccessService access;
    private final CurrentUser current;
    private final AuditLog audit;

    OrganizationService(OrganizationRepository organizations, OrganizationMemberRepository members,
                        OrganizationAccessService access, CurrentUser current, AuditLog audit) {
        this.organizations = organizations;
        this.members = members;
        this.access = access;
        this.current = current;
        this.audit = audit;
    }

    @Transactional
    public OrganizationView create(String name, String slug) {
        UUID actor = current.registerIfNeeded();
        UUID id = UUID.randomUUID();
        if (organizations.register(id, name.strip(), slug) == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Organization slug unavailable");
        }
        members.save(OrganizationMember.active(id, actor, "ORG_ADMIN"));
        audit.record(id, actor, "ORGANIZATION_CREATED", "ORGANIZATION", id);
        return new OrganizationView(id, name.strip(), slug);
    }

    public Results<OrganizationView> list(Pageable page) {
        return current.findId()
            .map(id -> Results.from(organizations.visibleTo(id, page).map(Organization::view)))
            .orElseGet(() -> new Results<>(List.of(), page.getPageNumber(), page.getPageSize(), false));
    }

    public OrganizationView get(UUID id) {
        access.requireActiveMembership(id, current.requireId());
        return active(id).view();
    }

    @Transactional
    public OrganizationView rename(UUID id, String name) {
        UUID actor = current.requireId();
        access.requireAdmin(id, actor);
        Organization organization = active(id);
        organization.rename(name);
        audit.record(id, actor, "ORGANIZATION_RENAMED", "ORGANIZATION", id);
        return organization.view();
    }

    private Organization active(UUID id) {
        return organizations.findByIdAndStatus(id, "ACTIVE")
            .orElseThrow(() -> new AccessDeniedException("Organization unavailable"));
    }
}
