package com.nexamind.ingestion.application;

import com.nexamind.ingestion.application.port.out.EventPublisher;
import com.nexamind.ingestion.application.port.out.OriginalDeletion;
import com.nexamind.ingestion.application.port.out.OutboxRepository;
import com.nexamind.shared.DependencyUnavailable;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.*;

class DocumentOutboxTest {
    private final OutboxRepository tasks = mock(OutboxRepository.class);
    private final EventPublisher events = mock(EventPublisher.class);
    private final OriginalDeletion storage = mock(OriginalDeletion.class);
    private final DocumentOutbox outbox = new DocumentOutbox(tasks, events, storage);

    @Test
    void brokerFailureLeavesTheEventForRetry() {
        var task = new OutboxRepository.Task(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
            UUID.randomUUID(), null);
        when(tasks.lockNext()).thenReturn(Optional.of(task));
        doThrow(new DependencyUnavailable(new IllegalStateException())).when(events).publish(any());
        outbox.dispatch();
        verify(events).publish(new EventPublisher.Ingestion(task.organizationId(), task.documentId(), task.jobId()));
        verify(tasks).retry(task.id());
        verify(tasks, never()).complete(any());
        verifyNoInteractions(storage);
    }

    @Test
    void completesOnlyAfterDeletion() {
        var task = new OutboxRepository.Task(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), null, "key");
        when(tasks.lockNext()).thenReturn(Optional.of(task));
        outbox.dispatch();
        var order = inOrder(storage, tasks);
        order.verify(storage).delete("key");
        order.verify(tasks).complete(task.id());
        verifyNoInteractions(events);
    }
}
