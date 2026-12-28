package com.example.platform.membership;

import java.util.UUID;

/** Bind only previously authorized values, for the lifetime of the current transaction. */
interface TenantContext {
    void setTenant(UUID authorizedOrganizationId, UUID actorId);
    void setInvitee(String verifiedEmail);
}
