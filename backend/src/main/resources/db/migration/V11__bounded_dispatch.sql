ALTER TABLE document_outbox ADD COLUMN exhausted_at timestamptz;
UPDATE document_outbox SET exhausted_at = now() WHERE attempts >= 8;
DROP INDEX idx_outbox_due;
CREATE INDEX idx_outbox_due ON document_outbox(next_attempt, id) WHERE exhausted_at IS NULL;
CREATE INDEX idx_invitation_issuer ON organization_invitations(organization_id, invited_by);
CREATE INDEX idx_usage_actor_operation ON usage_records(organization_id, user_id, operation);
