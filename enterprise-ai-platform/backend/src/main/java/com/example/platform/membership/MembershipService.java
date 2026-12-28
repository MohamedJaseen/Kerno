package com.example.platform.membership;

import java.util.Locale;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.example.platform.api.Results;
import com.example.platform.audit.AuditLog;
import com.example.platform.security.OrganizationAccessService;
import com.example.platform.security.TenantContextSetter;
import com.example.platform.user.CurrentUser;

@Service
@Transactional
class MembershipService {
    private final OrganizationMemberRepository members;
    private final InvitationRepository invitations;
    private final OrganizationAccessService access;
    private final CurrentUser current;
    private final TenantContextSetter context;
    private final AuditLog audit;

    MembershipService(OrganizationMemberRepository members, InvitationRepository invitations,
                      OrganizationAccessService access, CurrentUser current, TenantContextSetter context,
                      AuditLog audit) {
        this.members = members;
        this.invitations = invitations;
        this.access = access;
        this.current = current;
        this.context = context;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Results<MemberView> list(UUID org, Pageable page) {
        access.requireAdmin(org, current.requireId());
        return Results.from(members.listMembers(org, page));
    }

    @Transactional(readOnly = true)
    public Results<InvitationView> outstanding(UUID org, Pageable page) {
        access.requireAdmin(org, current.requireId());
        return Results.from(invitations.outstanding(org, page));
    }

    public InvitationView invite(UUID org, String address, String role) {
        UUID actor = lockAsAdmin(org);
        String email = address.toLowerCase(Locale.ROOT);
        if (members.hasMember(org, email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Membership already exists");
        }
        InvitationView invitation = invitations.create(org, actor, email, role).orElseThrow(() ->
            new ResponseStatusException(HttpStatus.CONFLICT, "Invitation already pending"));
        audit.record(org, actor, "INVITATION_CREATED", "INVITATION", invitation.id());
        return invitation;
    }

    public void revoke(UUID org, UUID id) {
        UUID actor = lockAsAdmin(org);
        if (!invitations.revoke(org, id)) {
            throw unavailable();
        }
        audit.record(org, actor, "INVITATION_REVOKED", "INVITATION", id);
    }

    @Transactional(readOnly = true)
    public Results<InvitationView> inbox(Pageable page) {
        String email = current.verifiedEmail();
        context.setInvitee(email);
        return Results.from(invitations.inbox(email, page));
    }

    public MemberView accept(UUID id) {
        String email = current.verifiedEmail();
        context.setInvitee(email);
        InvitationView invitation = invitations.lockOrganizationForInvitee(id, email)
            .orElseThrow(MembershipService::unavailable);
        UUID org = invitation.organizationId();
        if (!invitations.consume(org, id, email)) {
            throw unavailable();
        }
        UUID actor = current.registerInvitee(email);
        if (members.hasMember(org, email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Membership already exists");
        }
        OrganizationMember member = members.save(OrganizationMember.active(org, actor, invitation.role()));
        audit.record(org, actor, "INVITATION_ACCEPTED", "INVITATION", id);
        audit.record(org, actor, "MEMBER_JOINED", "MEMBERSHIP", member.getId());
        return member(org, member.getId());
    }

    public MemberView update(UUID org, UUID id, String role, String status) {
        UUID actor = lockAsAdmin(org);
        MemberView before = member(org, id);
        if (before.status() == MembershipStatus.INVITED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Invitation acceptance required");
        }
        String nextRole = role == null ? before.role() : role;
        MembershipStatus nextStatus = status == null ? before.status() : MembershipStatus.valueOf(status);
        if (before.activeAdmin() && (!nextRole.equals("ORG_ADMIN") || nextStatus != MembershipStatus.ACTIVE)) {
            relinquishAdmin(org, actor, before);
        }
        if (before.role().equals(nextRole) && before.status() == nextStatus) {
            return before;
        }
        if (members.updateMember(org, id, nextRole, nextStatus) != 1) {
            throw unavailable();
        }
        if (!before.role().equals(nextRole)) {
            String action = nextRole.equals("ORG_ADMIN") ? "MEMBER_PROMOTED" : "MEMBER_DEMOTED";
            audit.record(org, actor, action, "MEMBERSHIP", id);
        }
        if (before.status() != nextStatus) {
            String action = nextStatus == MembershipStatus.ACTIVE ? "MEMBER_REACTIVATED" : "MEMBER_SUSPENDED";
            audit.record(org, actor, action, "MEMBERSHIP", id);
        }
        return member(org, id);
    }

    public void remove(UUID org, UUID id) {
        UUID actor = lockAsAdmin(org);
        MemberView target = member(org, id);
        if (target.activeAdmin()) {
            relinquishAdmin(org, actor, target);
        }
        if (members.removeMember(org, id) != 1) {
            throw unavailable();
        }
        audit.record(org, actor, "MEMBER_REMOVED", "MEMBERSHIP", id);
    }

    private void relinquishAdmin(UUID org, UUID actor, MemberView admin) {
        if (!members.hasOtherActiveAdmin(org, admin.id())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An active administrator must remain");
        }
        for (UUID id : invitations.revokeByInviter(org, admin.userId())) {
            audit.record(org, actor, "INVITATION_REVOKED", "INVITATION", id);
        }
    }

    private UUID lockAsAdmin(UUID org) {
        UUID actor = current.requireId();
        members.lockOrganization(org, actor).orElseThrow(MembershipService::unavailable);
        access.requireAdmin(org, actor);
        return actor;
    }

    private MemberView member(UUID org, UUID id) {
        return members.member(org, id).orElseThrow(MembershipService::unavailable);
    }

    private static AccessDeniedException unavailable() {
        return new AccessDeniedException("Resource unavailable");
    }
}
