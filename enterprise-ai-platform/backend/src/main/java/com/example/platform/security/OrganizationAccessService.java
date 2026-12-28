package com.example.platform.security;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.example.platform.membership.MembershipStatus;
import com.example.platform.membership.OrganizationMember;
import com.example.platform.membership.OrganizationMemberRepository;

@Service
public class OrganizationAccessService {

    private final OrganizationMemberRepository memberships;
    private final TenantContextSetter tenant;

    public OrganizationAccessService(OrganizationMemberRepository memberships, TenantContextSetter tenant) {
        this.memberships = memberships;
        this.tenant = tenant;
    }

    @Transactional(readOnly = true)
    public OrganizationMember requireActiveMembership(UUID organizationId, UUID userId) {
        OrganizationMember member = memberships
            .findByOrganizationIdAndUserIdAndStatus(organizationId, userId, MembershipStatus.ACTIVE)
            .orElseThrow(() -> new AccessDeniedException("You do not have access to this organization"));
        tenant.setTenant(organizationId);
        return member;
    }

    @Transactional
    public void requireAdmin(UUID organizationId, UUID userId) {
        OrganizationMember member = requireActiveMembership(organizationId, userId);
        if (!"ORG_ADMIN".equals(member.getRole())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Organization administrator required");
        }
    }
}
