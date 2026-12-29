package com.nexamind.ingestion.application;

import com.nexamind.ingestion.application.port.out.EventPublisher;
import com.nexamind.ingestion.application.port.out.OriginalDeletion;
import com.nexamind.ingestion.application.port.out.OutboxRepository;
import com.nexamind.shared.DependencyUnavailable;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@ConditionalOnProperty(name = "nexamind.pipeline.enabled", havingValue = "true")
class DocumentOutbox {
    private final OutboxRepository tasks;
    private final EventPublisher events;
    private final OriginalDeletion storage;

    DocumentOutbox(OutboxRepository tasks, EventPublisher events, OriginalDeletion storage) {
        this.tasks = tasks;
        this.events = events;
        this.storage = storage;
    }

    @Scheduled(fixedDelay = 500)
    @Transactional
    public void dispatch() {
        tasks.lockNext().ifPresent(task -> {
            try {
                if (task.deleteKey() == null) {
                    events.publish(new EventPublisher.Ingestion(task.organizationId(), task.documentId(), task.jobId()));
                } else {
                    storage.delete(task.deleteKey());
                }
                tasks.complete(task.id());
            } catch (DependencyUnavailable e) {
                LoggerFactory.getLogger(DocumentOutbox.class).warn("Document event delivery failed: {}", task.id());
                tasks.retry(task.id());
            }
        });
    }
}
