package com.nexamind.audit.infrastructure;

import com.nexamind.audit.application.port.out.AuditLogPort;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
class JdbcAuditLog implements AuditLogPort {
    private final JdbcClient jdbc;

    JdbcAuditLog(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(UUID organizationId, UUID actor, String action, String resourceType, UUID resourceId) {
        jdbc.sql("""
            INSERT INTO audit_logs (organization_id, actor_id, action, resource_type, resource_id)
            VALUES (?, ?, ?, ?, ?)
            """).params(organizationId, actor, action, resourceType, resourceId).update();
    }
}
