package com.nexamind.ingestion.infrastructure;

import com.nexamind.ingestion.application.port.out.EventPublisher;
import com.nexamind.shared.DependencyUnavailable;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

interface EventPublisherContract {
    EventPublisher publisher();
    void simulateConfirmationTimeout() throws Exception;
    void verifyConfirmed(EventPublisher.Ingestion event) throws Exception;

    private EventPublisher.Ingestion event() {
        return new EventPublisher.Ingestion(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
    }

    @Test
    default void returnsOnlyAfterConfirmation() throws Exception {
        var event = event();
        publisher().publish(event);
        verifyConfirmed(event);
    }

    @Test
    default void unconfirmedDeliveryIsRetryable() throws Exception {
        simulateConfirmationTimeout();
        assertThatThrownBy(() -> publisher().publish(event())).isInstanceOf(DependencyUnavailable.class);
    }

    @Test
    default void preservesCallerCancellation() {
        var event = event();
        try {
            Thread.currentThread().interrupt();
            assertThatThrownBy(() -> publisher().publish(event)).isInstanceOf(DependencyUnavailable.class);
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
    }
}
