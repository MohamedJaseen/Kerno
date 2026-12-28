package com.example.platform.document;

import java.util.UUID;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import com.example.platform.shared.DependencyUnavailable;

@Component
@EnableScheduling
@ConditionalOnProperty(name = "nexamind.pipeline.enabled", havingValue = "true")
class DocumentOutbox {
    record Task(UUID id, UUID organizationId, UUID documentId, UUID jobId, String deleteKey) {}
    private final JdbcClient sql;
    private final EventPublisher events;
    private final ObjectStoragePort storage;

    DocumentOutbox(JdbcClient sql, EventPublisher events, ObjectStoragePort storage) {
        this.sql = sql;
        this.events = events;
        this.storage = storage;
    }

    @Scheduled(fixedDelay = 500)
    @Transactional
    public void dispatch() {
        sql.sql("""
            SELECT id, organization_id, document_id, job_id, delete_key FROM document_outbox
            WHERE next_attempt <= now() ORDER BY next_attempt LIMIT 1 FOR UPDATE SKIP LOCKED
            """).query(Task.class).optional().ifPresent(task -> {
                try {
                    if (task.deleteKey() == null) {
                        events.publish(new EventPublisher.Ingestion(task.organizationId(), task.documentId(), task.jobId()));
                    } else {
                        storage.delete(task.deleteKey());
                    }
                    sql.sql("DELETE FROM document_outbox WHERE id=?").param(task.id()).update();
                } catch (DependencyUnavailable e) {
                    LoggerFactory.getLogger(DocumentOutbox.class).warn("Retrying document event {}", task.id());
                    sql.sql("""
                        UPDATE document_outbox SET attempts=attempts+1,
                        next_attempt=now()+interval '2 seconds' * power(2,least(attempts,7)) WHERE id=?
                        """).param(task.id()).update();
                }
            });
    }
}
