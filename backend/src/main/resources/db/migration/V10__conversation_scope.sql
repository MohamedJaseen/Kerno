ALTER TABLE conversations ADD COLUMN knowledge_base_id UUID;
ALTER TABLE conversations ADD FOREIGN KEY (knowledge_base_id, organization_id)
    REFERENCES knowledge_bases(id, organization_id) ON DELETE CASCADE;
ALTER TABLE conversations ADD UNIQUE(organization_id, user_id, knowledge_base_id);
ALTER TABLE messages ADD COLUMN source_ids UUID[] NOT NULL DEFAULT '{}',
                     ADD COLUMN helpful BOOLEAN;

CREATE FUNCTION current_actor() RETURNS UUID LANGUAGE sql STABLE AS
    $$ SELECT NULLIF(current_setting('app.current_user_id',true),'')::uuid $$;
ALTER TABLE conversations ENABLE ROW LEVEL SECURITY;
ALTER TABLE conversations FORCE ROW LEVEL SECURITY;
CREATE POLICY personal_conversation ON conversations
    USING (organization_id=current_org() AND user_id=current_actor());
ALTER TABLE messages ENABLE ROW LEVEL SECURITY;
ALTER TABLE messages FORCE ROW LEVEL SECURITY;
CREATE POLICY personal_message ON messages
    USING (EXISTS (SELECT FROM conversations c WHERE c.id=conversation_id));
ALTER TABLE message_citations ENABLE ROW LEVEL SECURITY;
ALTER TABLE message_citations FORCE ROW LEVEL SECURITY;
CREATE POLICY personal_citation ON message_citations
    USING (EXISTS (SELECT FROM messages m WHERE m.id=message_id)
       AND EXISTS (SELECT FROM documents d WHERE d.id=document_id));
ALTER TABLE usage_records ENABLE ROW LEVEL SECURITY;
ALTER TABLE usage_records FORCE ROW LEVEL SECURITY;
CREATE POLICY personal_usage ON usage_records USING (organization_id=current_org() AND user_id=current_actor());
ALTER TABLE audit_logs ENABLE ROW LEVEL SECURITY;
ALTER TABLE audit_logs FORCE ROW LEVEL SECURITY;
CREATE POLICY audit_append ON audit_logs FOR INSERT TO nexamind_api WITH CHECK (true);
CREATE POLICY audit_reader ON audit_logs FOR SELECT TO nexamind_api USING (
    organization_id=current_org() AND EXISTS (
        SELECT FROM organization_members m WHERE m.user_id=current_actor()
        AND m.organization_id=current_org() AND m.role='ORG_ADMIN' AND m.status='ACTIVE'));
GRANT SELECT ON audit_logs, usage_records TO nexamind_api;
GRANT SELECT, INSERT ON conversations, messages, message_citations TO nexamind_api;
GRANT UPDATE(helpful) ON messages TO nexamind_api;
