-- A subject is unique only within its issuing authority. Existing users stay
-- unbound until an operator verifies and assigns their issuer.
ALTER TABLE users
    DROP CONSTRAINT users_identity_provider_id_key,
    ADD COLUMN identity_issuer VARCHAR(512),
    ADD CONSTRAINT uq_users_identity UNIQUE (identity_issuer, identity_provider_id);

CREATE INDEX idx_kb_org_created ON knowledge_bases (organization_id, created_at DESC, id);

ALTER TABLE knowledge_bases ENABLE ROW LEVEL SECURITY;
ALTER TABLE knowledge_bases FORCE ROW LEVEL SECURITY;
CREATE POLICY knowledge_bases_tenant_isolation ON knowledge_bases
    USING (organization_id = NULLIF(current_setting('app.current_org_id', true), '')::uuid)
    WITH CHECK (organization_id = NULLIF(current_setting('app.current_org_id', true), '')::uuid);

GRANT USAGE ON SCHEMA public TO nexamind_api;
GRANT SELECT, INSERT ON users, organizations, organization_members, knowledge_bases TO nexamind_api;
GRANT UPDATE (name) ON organizations TO nexamind_api;
GRANT UPDATE (name, description), DELETE ON knowledge_bases TO nexamind_api;
GRANT INSERT ON audit_logs TO nexamind_api;
