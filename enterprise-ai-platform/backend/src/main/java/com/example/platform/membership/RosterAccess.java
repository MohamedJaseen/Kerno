package com.example.platform.membership;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.example.platform.security.AuthorizationPolicy;
import com.example.platform.shared.ResourceUnavailable;
import com.example.platform.user.CurrentUser;

@Service
@Transactional(propagation = Propagation.MANDATORY)
class RosterAccess {
    private final OrganizationMemberRepository members;
    private final AuthorizationPolicy access;
    private final CurrentUser current;

    RosterAccess(OrganizationMemberRepository members, AuthorizationPolicy access, CurrentUser current) {
        this.members = members;
        this.access = access;
        this.current = current;
    }

    public void requireAdmin(UUID org) {
        access.requireAdmin(org, current.requireId());
    }

    public UUID lockAsAdmin(UUID org) {
        UUID actor = current.requireId();
        members.lockOrganization(org, actor).orElseThrow(ResourceUnavailable::new);
        access.requireAdmin(org, actor);
        return actor;
    }
}
