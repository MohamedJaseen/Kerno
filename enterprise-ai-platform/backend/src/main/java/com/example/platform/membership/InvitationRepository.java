package com.example.platform.membership;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;

interface InvitationRepository {
    Slice<InvitationView> inbox(String email, Pageable page);
    Slice<InvitationView> outstanding(UUID org, Pageable page);
    Optional<InvitationView> create(UUID org, UUID actor, String email, String role);

    /** Lock the organization until transaction end, then recheck expiry and recipient on consume. */
    Optional<InvitationView> lockOrganizationForInvitee(UUID id, String email);
    boolean consume(UUID org, UUID id, String email);

    boolean revoke(UUID org, UUID id);
    List<UUID> revokeByInviter(UUID org, UUID inviter);
}
