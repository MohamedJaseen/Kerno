package com.example.platform.membership;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.example.platform.membership.domain.MembershipStatus;
import com.example.platform.membership.domain.Role;
import com.example.platform.security.AuthorizationPolicy;
import com.example.platform.shared.PermissionDenied;
import com.example.platform.shared.ResourceUnavailable;

@Service
@Transactional(propagation = Propagation.MANDATORY)
class MemberAuthorization implements AuthorizationPolicy {

    private final OrganizationMemberRepository memberships;
    private final TenantContext tenant;

    MemberAuthorization(OrganizationMemberRepository memberships, TenantContext tenant) {
        this.memberships = memberships;
        this.tenant = tenant;
    }

    private OrganizationMember active(UUID organizationId, UUID userId) {
        return memberships
            .findByOrganizationIdAndUserIdAndStatus(organizationId, userId, MembershipStatus.ACTIVE)
            .orElseThrow(ResourceUnavailable::new);
    }

    @Override
    public void requireActiveMembership(UUID organizationId, UUID userId) {
        active(organizationId, userId);
        tenant.setTenant(organizationId, userId);
    }

    @Override
    public void requireAdmin(UUID organizationId, UUID userId) {
        if (active(organizationId, userId).getRole() != Role.ORG_ADMIN) {
            throw new PermissionDenied("Organization administrator required");
        }
        tenant.setTenant(organizationId, userId);
    }
}
