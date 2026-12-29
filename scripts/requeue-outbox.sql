\set ON_ERROR_STOP on
-- Requires an authorized operator and explicit tenant and event identifiers.
UPDATE document_outbox
SET attempts = 0, exhausted_at = NULL, next_attempt = now()
WHERE id = :'event'::uuid AND organization_id = :'org'::uuid AND exhausted_at IS NOT NULL
RETURNING id, organization_id, document_id;
