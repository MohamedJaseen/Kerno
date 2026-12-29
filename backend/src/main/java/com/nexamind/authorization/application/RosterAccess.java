package com.nexamind.authorization.application;

import com.nexamind.authorization.application.port.in.AuthorizationPolicy;
import com.nexamind.authorization.application.port.out.OrganizationMemberRepository;
import com.nexamind.identity.application.port.in.CurrentUser;
import com.nexamind.shared.ResourceUnavailable;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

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
