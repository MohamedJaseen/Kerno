package com.nexamind.authorization.application.port.in;

import java.util.UUID;

/**
 * Check live organization and membership status, then scope the current
 * transaction to that organization. A failed check must not establish access.
 */
public interface AuthorizationPolicy {
    void requireActiveMembership(UUID organizationId, UUID userId);
    void requireAdmin(UUID organizationId, UUID userId);
}
