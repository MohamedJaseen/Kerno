package com.example.platform.membership;

import java.util.UUID;

/** Called only inside the transaction that creates a new organization. */
public interface FoundingMembership {
    void appointFounder(UUID newOrganizationId, UUID creatorId);
}
