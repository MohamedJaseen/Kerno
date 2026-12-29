package com.nexamind.authorization.application.port.out;

import java.util.UUID;

/** Bind only previously authorized values, for the lifetime of the current transaction. */
public interface TenantContext {
    void setTenant(UUID authorizedOrganizationId, UUID actorId);
    void setInvitee(String verifiedEmail);
}
