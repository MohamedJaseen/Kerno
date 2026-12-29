package com.nexamind.authorization.application;

import com.nexamind.audit.application.port.out.AuditLogPort;
import com.nexamind.authorization.application.port.in.Invitations;
import com.nexamind.authorization.application.port.out.InvitationRepository;
import com.nexamind.authorization.application.port.out.OrganizationMemberRepository;
import com.nexamind.authorization.application.port.out.TenantContext;
import com.nexamind.authorization.domain.InvitationView;
import com.nexamind.authorization.domain.MemberView;
import com.nexamind.authorization.domain.Role;
import com.nexamind.identity.application.port.in.CurrentUser;
import com.nexamind.shared.Conflict;
import com.nexamind.shared.ResourceUnavailable;
import com.nexamind.shared.Results;
import java.util.Locale;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
class InvitationService implements Invitations {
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
    @Override
    public Results<InvitationView> outstanding(UUID org, Pageable page) {
        access.requireAdmin(org);
        return Results.from(invitations.outstanding(org, page));
    }

    @Override
    public InvitationView invite(UUID org, String address, Role role) {
        UUID actor = access.lockAsAdmin(org);
        String email = address.toLowerCase(Locale.ROOT);
        requireNonmember(org, email);
        InvitationView invitation = invitations.create(org, actor, email, role.name())
            .orElseThrow(() -> new Conflict("Invitation already pending"));
        audit.record(org, actor, "INVITATION_CREATED", "INVITATION", invitation.id());
        return invitation;
    }

    @Override
    public void revoke(UUID org, UUID id) {
        UUID actor = access.lockAsAdmin(org);
        if (!invitations.revoke(org, id)) {
            throw new ResourceUnavailable();
        }
        audit.record(org, actor, "INVITATION_REVOKED", "INVITATION", id);
    }

    @Transactional(readOnly = true)
    @Override
    public Results<InvitationView> inbox(Pageable page) {
        String email = current.verifiedEmail();
        context.setInvitee(email);
        return Results.from(invitations.inbox(email, page));
    }

    @Override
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
        UUID membership = members.add(org, actor, Role.valueOf(invitation.role()));
        audit.record(org, actor, "INVITATION_ACCEPTED", "INVITATION", id);
        audit.record(org, actor, "MEMBER_JOINED", "MEMBERSHIP", membership);
        return members.member(org, membership).orElseThrow(ResourceUnavailable::new);
    }

    private void requireNonmember(UUID org, String email) {
        if (members.hasMember(org, email)) {
            throw new Conflict("Membership already exists");
        }
    }
}
