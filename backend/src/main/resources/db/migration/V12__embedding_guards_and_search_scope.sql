-- V3 already stores vector(384) and enforces one chunk index per document.
-- Apply the new guard to future writes without changing historical rows.
ALTER TABLE document_chunks ADD CONSTRAINT ck_chunk_embedding_unit
    CHECK (embedding IS NOT NULL AND abs(vector_norm(embedding) - 1) < 0.001) NOT VALID;

-- The isolated core profile has no retrieval login. Retrieval only needs these
-- four fields to check the base and status; names and storage keys stay private.
DO $$
BEGIN
    IF EXISTS (SELECT FROM pg_roles WHERE rolname='nexamind_rag') THEN
        GRANT SELECT (id, organization_id, knowledge_base_id, status) ON documents TO nexamind_rag;
        CREATE POLICY rag_ready_version ON documents AS RESTRICTIVE FOR SELECT TO nexamind_rag
            USING (organization_id = current_org() AND status = 'READY'
                AND knowledge_base_id = NULLIF(current_setting('app.knowledge_base_id', true), '')::uuid
                AND id = ANY(string_to_array(current_setting('app.document_ids', true), ',')::uuid[]));
    END IF;
END $$;
