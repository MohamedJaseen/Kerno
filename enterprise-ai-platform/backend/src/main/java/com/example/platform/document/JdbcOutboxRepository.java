package com.example.platform.document;

import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcOutboxRepository implements OutboxRepository {
    private final JdbcClient sql;

    JdbcOutboxRepository(JdbcClient sql) { this.sql = sql; }

    @Override
    public Optional<Task> lockNext() {
        return sql.sql("""
            SELECT id, organization_id, document_id, job_id, delete_key FROM document_outbox
            WHERE next_attempt <= now() ORDER BY next_attempt LIMIT 1 FOR UPDATE SKIP LOCKED
            """).query(Task.class).optional();
    }

    @Override
    public void complete(UUID id) {
        sql.sql("DELETE FROM document_outbox WHERE id=?").param(id).update();
    }

    @Override
    public void retry(UUID id) {
        sql.sql("""
            UPDATE document_outbox SET attempts=attempts+1,
            next_attempt=now()+interval '2 seconds' * power(2,least(attempts,7)) WHERE id=?
            """).param(id).update();
    }
}
