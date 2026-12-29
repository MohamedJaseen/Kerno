-- Run with a maintenance identity. Return identifiers only; never expose object keys.
SELECT count(*) FILTER (WHERE exhausted_at IS NOT NULL) AS exhausted,
       count(*) FILTER (WHERE exhausted_at IS NULL AND next_attempt <= now()) AS due,
       min(created_at) FILTER (WHERE exhausted_at IS NULL) AS oldest_pending
FROM document_outbox;

SELECT id, organization_id, document_id, job_id, attempts, exhausted_at
FROM document_outbox WHERE exhausted_at IS NOT NULL
ORDER BY exhausted_at, id LIMIT 100;
