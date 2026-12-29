package com.nexamind.document.infrastructure;

import com.nexamind.document.application.port.out.DocumentReader;
import com.nexamind.document.application.port.out.DocumentWriter;
import com.nexamind.document.domain.Entry;
import com.nexamind.document.domain.Upload;
import com.nexamind.shared.ResourceUnavailable;
import com.nexamind.shared.Conflict;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcDocumentCatalog implements DocumentReader, DocumentWriter {
    private static final String SELECT = """
        SELECT d.id, d.knowledge_base_id, d.filename, d.mime_type, d.checksum, COALESCE(d.size_bytes,0) size_bytes,
               d.version, CASE WHEN d.status='READY' THEN 'COMPLETED' ELSE d.status END AS status, d.created_at,
               EXISTS(SELECT FROM document_permissions p WHERE p.organization_id=d.organization_id
                      AND p.document_id=d.id AND p.principal_type='ORG_ROLE'
                      AND p.principal_id='MEMBER' AND p.permission='READ') AS shared
        FROM documents d WHERE d.organization_id=? AND d.status NOT IN ('ARCHIVED','DELETED')
        """;
    private final JdbcClient sql;

    JdbcDocumentCatalog(JdbcClient sql) { this.sql = sql; }

    @Override
    public void requireBase(UUID org, UUID base) { checkBase(org, base, false); }

    @Override
    public void lockBase(UUID org, UUID base) { checkBase(org, base, true); }

    private void checkBase(UUID org, UUID base, boolean lock) {
        sql.sql("SELECT id FROM knowledge_bases WHERE organization_id=? AND id=?" + (lock ? " FOR UPDATE" : ""))
            .params(org, base).query(UUID.class).optional().orElseThrow(ResourceUnavailable::new);
    }

    @Override
    public void insert(UUID org, UUID actor, UUID base, UUID id, String key, Upload file) {
        sql.sql("""
            INSERT INTO documents(id,organization_id,knowledge_base_id,uploaded_by,filename,object_key,mime_type,
                                  checksum,size_bytes,version)
            SELECT ?,?,?,?,?,?,?,?,?,COALESCE(MAX(version),0)+1 FROM documents
            WHERE organization_id=? AND knowledge_base_id=? AND filename=?
            """).params(id, org, base, actor, file.filename(), key, file.mediaType(), file.checksum(),
                file.size(), org, base, file.filename()).update();
    }

    @Override
    public Entry find(UUID org, UUID id) {
        return sql.sql(SELECT + " AND d.id=?").params(org, id).query(Entry.class)
            .optional().orElseThrow(ResourceUnavailable::new);
    }

    @Override
    public List<Entry> list(UUID org, UUID base, int limit, long offset) {
        return sql.sql(SELECT + " AND d.knowledge_base_id=? ORDER BY d.created_at DESC,d.id LIMIT ? OFFSET ?")
            .params(org, base, limit, offset).query(Entry.class).list();
    }

    @Override
    public List<UUID> ready(UUID org, UUID base) {
        var versions = sql.sql("""
            SELECT DISTINCT ON (filename) id FROM documents
            WHERE organization_id=? AND knowledge_base_id=? AND status='READY'
            ORDER BY filename,version DESC,id LIMIT 10001
            """).params(org, base).query(UUID.class).list();
        if (versions.size() > 10000) throw new Conflict("Knowledge base exceeds the 10000 document retrieval limit");
        return versions;
    }

    @Override
    public String key(UUID org, UUID id) {
        return sql.sql("SELECT object_key FROM documents WHERE organization_id=? AND id=?")
            .params(org, id).query(String.class).optional().orElseThrow(ResourceUnavailable::new);
    }

    @Override
    public void share(UUID org, UUID id, boolean shared) {
        if (shared) {
            sql.sql("""
                INSERT INTO document_permissions(organization_id,document_id,principal_type,principal_id,permission)
                VALUES (?,?,'ORG_ROLE','MEMBER','READ') ON CONFLICT DO NOTHING
                """).params(org, id).update();
        } else {
            sql.sql("""
                DELETE FROM document_permissions WHERE organization_id=? AND document_id=?
                AND principal_type='ORG_ROLE' AND principal_id='MEMBER' AND permission='READ'
                """).params(org, id).update();
        }
    }

    @Override
    public void enqueue(UUID org, UUID id) {
        UUID job = UUID.randomUUID();
        sql.sql("INSERT INTO ingestion_jobs(id,organization_id,document_id) VALUES(?,?,?)").params(job, org, id).update();
        sql.sql("INSERT INTO document_outbox(organization_id,document_id,job_id) VALUES(?,?,?)")
            .params(org, id, job).update();
    }

    @Override
    public boolean resetFailed(UUID org, UUID id) {
        return sql.sql("UPDATE documents SET status='UPLOADED' WHERE organization_id=? AND id=? AND status='FAILED'")
            .params(org, id).update() == 1;
    }

    @Override
    public void remove(UUID org, UUID id) {
        sql.sql("INSERT INTO document_outbox(organization_id,document_id,delete_key) VALUES(?,?,?)")
            .params(org, id, key(org, id)).update();
        if (sql.sql("DELETE FROM documents WHERE organization_id=? AND id=?").params(org, id).update() == 0) {
            throw new ResourceUnavailable();
        }
    }
}
