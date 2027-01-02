-- Keep each pre-existing thread as the default for the original /questions API.
ALTER TABLE conversations
    DROP CONSTRAINT conversations_organization_id_user_id_knowledge_base_id_key,
    ADD COLUMN is_default boolean NOT NULL DEFAULT true,
    ADD COLUMN revision bigint NOT NULL DEFAULT 0,
    ADD COLUMN updated_at timestamptz;
ALTER TABLE conversations ALTER COLUMN is_default SET DEFAULT false;
CREATE UNIQUE INDEX uq_default_conversation
    ON conversations(organization_id,user_id,knowledge_base_id) WHERE is_default;
CREATE INDEX idx_personal_threads
    ON conversations(organization_id,user_id,knowledge_base_id,coalesce(updated_at,created_at) DESC,id DESC);

-- Historical citations have a verified chunk but no persisted excerpt.
ALTER TABLE message_citations ADD COLUMN quote text CHECK (length(quote) BETWEEN 1 AND 760);
GRANT DELETE, UPDATE(title,revision,updated_at) ON conversations TO nexamind_api;
