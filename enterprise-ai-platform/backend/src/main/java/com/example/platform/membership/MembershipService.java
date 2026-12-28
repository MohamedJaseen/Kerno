package com.example.platform.membership;

import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.example.platform.audit.AuditLogPort;
import com.example.platform.membership.domain.MembershipState;
import com.example.platform.membership.domain.MembershipStatus;
import com.example.platform.membership.domain.Role;
import com.example.platform.shared.ResourceUnavailable;
import com.example.platform.shared.Results;

@Service
@Transactional
class MembershipService implements FoundingMembership {
    private final OrganizationMemberRepository members;
    private final InvitationService invitations;
    private final RosterAccess access;
    private final AuditLogPort audit;

    MembershipService(OrganizationMemberRepository members, InvitationService invitations,
                      RosterAccess access, AuditLogPort audit) {
        this.members = members;
        this.invitations = invitations;
        this.access = access;
        this.audit = audit;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void appointFounder(UUID newOrganizationId, UUID creatorId) {
        members.save(OrganizationMember.active(newOrganizationId, creatorId, Role.ORG_ADMIN));
    }

    @Transactional(readOnly = true)
    public Results<MemberView> list(UUID org, Pageable page) {
        access.requireAdmin(org);
        return Results.from(members.listMembers(org, page));
    }

    public MemberView update(UUID org, UUID id, Role role, MembershipStatus status) {
        UUID actor = access.lockAsAdmin(org);
        MemberView before = member(org, id);
        MembershipState next = before.state().change(role, status);
        if (before.state().equals(next)) {
            return before;
        }
        if (!next.activeAdmin()) {
            relinquishAdmin(org, actor, before);
        }
        if (members.updateMember(org, id, next.role(), next.status()) != 1) {
            throw new ResourceUnavailable();
        }
        if (before.role() != next.role()) {
            String action = next.role() == Role.ORG_ADMIN ? "MEMBER_PROMOTED" : "MEMBER_DEMOTED";
            audit.record(org, actor, action, "MEMBERSHIP", id);
        }
        if (before.status() != next.status()) {
            String action = next.status() == MembershipStatus.ACTIVE ? "MEMBER_REACTIVATED" : "MEMBER_SUSPENDED";
            audit.record(org, actor, action, "MEMBERSHIP", id);
        }
        return member(org, id);
    }

    public void remove(UUID org, UUID id) {
        UUID actor = access.lockAsAdmin(org);
        relinquishAdmin(org, actor, member(org, id));
        if (members.removeMember(org, id) != 1) {
            throw new ResourceUnavailable();
        }
        audit.record(org, actor, "MEMBER_REMOVED", "MEMBERSHIP", id);
    }

    private void relinquishAdmin(UUID org, UUID actor, MemberView member) {
        if (member.state().activeAdmin()) {
            member.state().requireSuccessor(members.hasOtherActiveAdmin(org, member.id()));
            invitations.revokeIssuedBy(org, actor, member.userId());
        }
    }

    private MemberView member(UUID org, UUID id) {
        return members.member(org, id).orElseThrow(ResourceUnavailable::new);
    }
}
