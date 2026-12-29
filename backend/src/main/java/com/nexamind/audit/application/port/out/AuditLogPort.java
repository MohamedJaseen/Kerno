package com.nexamind.audit.application.port.out;

import java.util.UUID;

/**
 * Append one event in the caller's transaction. Failure must abort the mutation;
 * implementations must never commit independently or defer to a background task.
 */
public interface AuditLogPort {
    void record(UUID organizationId, UUID actor, String action, String resourceType, UUID resourceId);
}
