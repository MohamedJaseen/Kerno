package com.example.platform.membership;

import java.util.Locale;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.example.platform.audit.AuditLogPort;
import com.example.platform.membership.domain.Role;
import com.example.platform.shared.Conflict;
import com.example.platform.shared.ResourceUnavailable;
import com.example.platform.shared.Results;
import com.example.platform.user.CurrentUser;

@Service
@Transactional
class InvitationService {
    private final OrganizationMemberRepository members;
    private final InvitationRepository invitations;
    private final RosterAccess access;
    private final CurrentUser current;
    private final TenantContext context;
    private final AuditLogPort audit;

    InvitationService(OrganizationMemberRepository members, InvitationRepository invitations, RosterAccess access,
                      CurrentUser current, TenantContext context, AuditLogPort audit) {
        this.members = members;
        this.invitations = invitations;
        this.access = access;
        this.current = current;
        this.context = context;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Results<InvitationView> outstanding(UUID org, Pageable page) {
        access.requireAdmin(org);
        return Results.from(invitations.outstanding(org, page));
    }

    public InvitationView invite(UUID org, String address, Role role) {
        UUID actor = access.lockAsAdmin(org);
        String email = address.toLowerCase(Locale.ROOT);
        requireNonmember(org, email);
        InvitationView invitation = invitations.create(org, actor, email, role.name())
            .orElseThrow(() -> new Conflict("Invitation already pending"));
        audit.record(org, actor, "INVITATION_CREATED", "INVITATION", invitation.id());
        return invitation;
    }

    public void revoke(UUID org, UUID id) {
        UUID actor = access.lockAsAdmin(org);
        if (!invitations.revoke(org, id)) {
            throw new ResourceUnavailable();
        }
        audit.record(org, actor, "INVITATION_REVOKED", "INVITATION", id);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void revokeIssuedBy(UUID org, UUID actor, UUID inviter) {
        for (UUID id : invitations.revokeByInviter(org, inviter)) {
            audit.record(org, actor, "INVITATION_REVOKED", "INVITATION", id);
        }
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
            .orElseThrow(ResourceUnavailable::new);
        UUID org = invitation.organizationId();
        if (!invitations.consume(org, id, email)) {
            throw new ResourceUnavailable();
        }
        UUID actor = current.registerInvitee(email);
        requireNonmember(org, email);
        OrganizationMember member = members.save(OrganizationMember.active(org, actor, Role.valueOf(invitation.role())));
        audit.record(org, actor, "INVITATION_ACCEPTED", "INVITATION", id);
        audit.record(org, actor, "MEMBER_JOINED", "MEMBERSHIP", member.getId());
        return members.member(org, member.getId()).orElseThrow(ResourceUnavailable::new);
    }

    private void requireNonmember(UUID org, String email) {
        if (members.hasMember(org, email)) {
            throw new Conflict("Membership already exists");
        }
    }
}
