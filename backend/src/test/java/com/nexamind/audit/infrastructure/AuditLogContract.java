package com.nexamind.audit.infrastructure;

import com.nexamind.audit.application.port.out.AuditLogPort;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Reuse against each adapter, supplying its transaction and independent read fixtures. */
public interface AuditLogContract {
    record Event(UUID organizationId, UUID actorId, String action, String resourceType, UUID resourceId) {
        void appendTo(AuditLogPort log) {
            log.record(organizationId, actorId, action, resourceType, resourceId);
        }
    }

    AuditLogPort auditLog();
    Event newEvent() throws Exception;
    void inTransaction(Runnable work, boolean rollback);
    List<Event> eventsFor(UUID resourceId);

    @Test
    default void commitsOneEventWithExactTenantAndActor() throws Exception {
        Event event = newEvent();
        inTransaction(() -> event.appendTo(auditLog()), false);
        assertThat(eventsFor(event.resourceId())).containsExactly(event);
    }

    @Test
    default void rollbackLeavesNoAuditEntry() throws Exception {
        Event event = newEvent();
        inTransaction(() -> event.appendTo(auditLog()), true);
        assertThat(eventsFor(event.resourceId())).isEmpty();
    }

    @Test
    default void rejectsWritesWithoutACallerTransaction() throws Exception {
        Event event = newEvent();
        assertThatThrownBy(() -> event.appendTo(auditLog())).isInstanceOf(RuntimeException.class);
        assertThat(eventsFor(event.resourceId())).isEmpty();
    }
}
