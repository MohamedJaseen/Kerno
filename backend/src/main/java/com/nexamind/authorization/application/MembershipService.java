package com.nexamind.authorization.application;

import com.nexamind.audit.application.port.out.AuditLogPort;
import com.nexamind.authorization.application.port.in.FoundingMembership;
import com.nexamind.authorization.application.port.in.ManageMembers;
import com.nexamind.authorization.application.port.out.InvitationRepository;
import com.nexamind.authorization.application.port.out.OrganizationMemberRepository;
import com.nexamind.authorization.domain.MemberView;
import com.nexamind.authorization.domain.MembershipState;
import com.nexamind.authorization.domain.MembershipStatus;
import com.nexamind.authorization.domain.Role;
import com.nexamind.shared.ResourceUnavailable;
import com.nexamind.shared.Results;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
class MembershipService implements ManageMembers, FoundingMembership {
    private final OrganizationMemberRepository members;
    private final InvitationRepository invitations;
    private final RosterAccess access;
    private final AuditLogPort audit;

    MembershipService(OrganizationMemberRepository members, InvitationRepository invitations,
                      RosterAccess access, AuditLogPort audit) {
        this.members = members;
        this.invitations = invitations;
        this.access = access;
        this.audit = audit;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void appointFounder(UUID newOrganizationId, UUID creatorId) {
        members.add(newOrganizationId, creatorId, Role.ORG_ADMIN);
    }

    @Transactional(readOnly = true)
    @Override
    public Results<MemberView> list(UUID org, Pageable page) {
        access.requireAdmin(org);
        return Results.from(members.listMembers(org, page));
    }

    @Override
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

    @Override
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
            invitations.revokeAndAuditByInviter(org, actor, member.userId());
        }
    }

    private MemberView member(UUID org, UUID id) {
        return members.member(org, id).orElseThrow(ResourceUnavailable::new);
    }
}
