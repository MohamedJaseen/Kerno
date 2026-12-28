ALTER TABLE documents ADD COLUMN size_bytes BIGINT CHECK (size_bytes > 0);
CREATE INDEX idx_documents_versions ON documents(organization_id, knowledge_base_id, filename, version DESC);
ALTER TABLE document_permissions ADD COLUMN organization_id UUID;
UPDATE document_permissions p SET organization_id = d.organization_id FROM documents d WHERE p.document_id = d.id;
ALTER TABLE document_permissions ALTER COLUMN organization_id SET NOT NULL;
ALTER TABLE document_permissions ADD FOREIGN KEY (document_id, organization_id)
    REFERENCES documents(id, organization_id) ON DELETE CASCADE;

CREATE FUNCTION current_org() RETURNS UUID LANGUAGE sql STABLE AS
    $$ SELECT NULLIF(current_setting('app.current_org_id', true), '')::uuid $$;

ALTER TABLE document_permissions ENABLE ROW LEVEL SECURITY;
ALTER TABLE document_permissions FORCE ROW LEVEL SECURITY;
CREATE POLICY permission_tenant ON document_permissions USING (organization_id = current_org());

-- This policy combines with V6's organization check. A guessed document id
-- cannot bypass the current membership or a revoked sharing grant.
CREATE POLICY document_reader ON documents AS RESTRICTIVE FOR SELECT TO nexamind_api
USING (EXISTS (
    SELECT 1 FROM organization_members m JOIN organizations o ON o.id = m.organization_id
    WHERE m.organization_id = documents.organization_id AND o.status = 'ACTIVE' AND m.status = 'ACTIVE'
      AND m.user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
      AND (m.role = 'ORG_ADMIN' OR EXISTS (
          SELECT 1 FROM document_permissions p WHERE p.document_id = documents.id
            AND ((p.principal_type = 'ORG_ROLE' AND p.principal_id = m.role)
              OR (p.principal_type = 'USER' AND p.principal_id = m.user_id::text))
      ))
));

ALTER TABLE ingestion_jobs ENABLE ROW LEVEL SECURITY;
ALTER TABLE ingestion_jobs FORCE ROW LEVEL SECURITY;
CREATE POLICY jobs_tenant ON ingestion_jobs USING (organization_id = current_org());
ALTER TABLE document_chunks ENABLE ROW LEVEL SECURITY;
ALTER TABLE document_chunks FORCE ROW LEVEL SECURITY;
CREATE POLICY chunk_scope ON document_chunks USING (
    organization_id = current_org() AND document_id = ANY(
        string_to_array(current_setting('app.document_ids', true), ',')::uuid[])
);
CREATE POLICY citation_read ON document_chunks FOR SELECT TO nexamind_api USING (
    organization_id = current_org() AND EXISTS (SELECT 1 FROM documents d WHERE d.id = document_id AND d.status='READY')
);

-- Dispatch metadata only; no original bytes or extracted content.
CREATE TABLE document_outbox (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    document_id UUID NOT NULL,
    job_id UUID,
    delete_key TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    next_attempt TIMESTAMPTZ NOT NULL DEFAULT now(),
    attempts INT NOT NULL DEFAULT 0,
    CHECK ((job_id IS NULL) <> (delete_key IS NULL))
);
CREATE INDEX idx_outbox_due ON document_outbox(next_attempt);
GRANT SELECT, INSERT, DELETE ON documents, document_permissions TO nexamind_api;
GRANT SELECT, INSERT, UPDATE ON ingestion_jobs TO nexamind_api;
GRANT UPDATE(status) ON documents TO nexamind_api;
GRANT SELECT, INSERT, UPDATE, DELETE ON document_outbox TO nexamind_api;
GRANT SELECT ON document_chunks TO nexamind_api;
GRANT INSERT ON usage_records TO nexamind_api;

-- The isolated application-only profile does not provision Python logins.
DO $$
BEGIN
    IF EXISTS (SELECT FROM pg_roles WHERE rolname='nexamind_worker') THEN
        GRANT SELECT, UPDATE(status) ON documents TO nexamind_worker;
        GRANT SELECT, UPDATE(status, attempt_count, error_message, updated_at) ON ingestion_jobs TO nexamind_worker;
        GRANT INSERT, SELECT, DELETE ON document_chunks TO nexamind_worker;
        CREATE POLICY worker_document ON documents AS RESTRICTIVE TO nexamind_worker
            USING (id = NULLIF(current_setting('app.document_ids', true), '')::uuid);
        CREATE POLICY worker_job ON ingestion_jobs AS RESTRICTIVE TO nexamind_worker
            USING (id = NULLIF(current_setting('app.job_id', true), '')::uuid);
    END IF;
    IF EXISTS (SELECT FROM pg_roles WHERE rolname='nexamind_rag') THEN
        GRANT SELECT ON document_chunks TO nexamind_rag;
    END IF;
END $$;
