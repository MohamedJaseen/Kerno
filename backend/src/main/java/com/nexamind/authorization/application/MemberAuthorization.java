package com.nexamind.authorization.application;

import com.nexamind.authorization.application.port.in.AuthorizationPolicy;
import com.nexamind.authorization.application.port.out.OrganizationMemberRepository;
import com.nexamind.authorization.application.port.out.TenantContext;
import com.nexamind.authorization.domain.Role;
import com.nexamind.shared.PermissionDenied;
import com.nexamind.shared.ResourceUnavailable;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(propagation = Propagation.MANDATORY)
class MemberAuthorization implements AuthorizationPolicy {

    private final OrganizationMemberRepository memberships;
    private final TenantContext tenant;

    MemberAuthorization(OrganizationMemberRepository memberships, TenantContext tenant) {
        this.memberships = memberships;
        this.tenant = tenant;
    }

    private Role active(UUID organizationId, UUID userId) {
        return memberships
            .activeRole(organizationId, userId)
            .orElseThrow(ResourceUnavailable::new);
    }

    @Override
    public void requireActiveMembership(UUID organizationId, UUID userId) {
        active(organizationId, userId);
        tenant.setTenant(organizationId, userId);
    }

    @Override
    public void requireAdmin(UUID organizationId, UUID userId) {
        if (active(organizationId, userId) != Role.ORG_ADMIN) {
            throw new PermissionDenied("Organization administrator required");
        }
        tenant.setTenant(organizationId, userId);
    }
}
