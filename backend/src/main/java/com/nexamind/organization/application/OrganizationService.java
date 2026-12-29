package com.nexamind.organization.application;

import com.nexamind.audit.application.port.out.AuditLogPort;
import com.nexamind.authorization.application.port.in.AuthorizationPolicy;
import com.nexamind.authorization.application.port.in.FoundingMembership;
import com.nexamind.identity.application.port.in.CurrentUser;
import com.nexamind.organization.application.port.in.Organizations;
import com.nexamind.organization.application.port.out.OrganizationRepository;
import com.nexamind.organization.domain.OrganizationView;
import com.nexamind.shared.Conflict;
import com.nexamind.shared.ResourceUnavailable;
import com.nexamind.shared.Results;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
class OrganizationService implements Organizations {
    private final OrganizationRepository organizations;
    private final FoundingMembership members;
    private final AuthorizationPolicy access;
    private final CurrentUser current;
    private final AuditLogPort audit;

    OrganizationService(OrganizationRepository organizations, FoundingMembership members,
                        AuthorizationPolicy access, CurrentUser current, AuditLogPort audit) {
        this.organizations = organizations;
        this.members = members;
        this.access = access;
        this.current = current;
        this.audit = audit;
    }

    @Transactional
    @Override
    public OrganizationView create(String name, String slug) {
        UUID actor = current.registerIfNeeded();
        UUID id = UUID.randomUUID();
        if (organizations.register(id, name.strip(), slug) == 0) {
            throw new Conflict("Organization slug unavailable");
        }
        members.appointFounder(id, actor);
        audit.record(id, actor, "ORGANIZATION_CREATED", "ORGANIZATION", id);
        return new OrganizationView(id, name.strip(), slug);
    }

    @Override
    public Results<OrganizationView> list(Pageable page) {
        return current.findId()
            .map(id -> Results.from(organizations.list(id, page)))
            .orElseGet(() -> new Results<>(List.of(), page.getPageNumber(), page.getPageSize(), false));
    }

    @Override
    public OrganizationView get(UUID id) {
        access.requireActiveMembership(id, current.requireId());
        return active(id);
    }

    @Transactional
    @Override
    public OrganizationView rename(UUID id, String name) {
        UUID actor = current.requireId();
        access.requireAdmin(id, actor);
        OrganizationView organization = organizations.rename(id, name.strip()).orElseThrow(ResourceUnavailable::new);
        audit.record(id, actor, "ORGANIZATION_RENAMED", "ORGANIZATION", id);
        return organization;
    }

    private OrganizationView active(UUID id) {
        return organizations.active(id)
            .orElseThrow(ResourceUnavailable::new);
    }
}
