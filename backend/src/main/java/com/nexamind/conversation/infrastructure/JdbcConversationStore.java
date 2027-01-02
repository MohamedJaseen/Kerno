package com.nexamind.conversation.infrastructure;

import com.nexamind.conversation.application.port.out.ConversationStore;
import com.nexamind.conversation.application.port.in.Questions.Reply;
import com.nexamind.conversation.domain.Conversation;
import com.nexamind.document.application.port.in.AuthorizedCorpus.Scope;
import com.nexamind.conversation.domain.Message;
import com.nexamind.retrieval.domain.Answer;
import com.nexamind.shared.Conflict;
import com.nexamind.shared.ResourceUnavailable;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

@Repository
class JdbcConversationStore implements ConversationStore {
    private static final String OWNER = "organization_id=? AND user_id=? AND knowledge_base_id=?";
    private static final String SUMMARY = """
        id,coalesce(title,'New conversation') AS title,created_at,coalesce(updated_at,created_at) AS updated_at
        """;
    private final JdbcClient sql;
    private final JsonMapper json;

    JdbcConversationStore(JdbcClient sql, JsonMapper json) {
        this.sql = sql;
        this.json = json;
    }

    @Override
    public Conversation create(Scope scope, String title) {
        return sql.sql("""
            INSERT INTO conversations(organization_id,user_id,knowledge_base_id,title)
            VALUES (?,?,?,nullif(trim(?),'')) RETURNING
            """ + SUMMARY).params(scope.organizationId(), scope.userId(), scope.knowledgeBaseId(), title)
            .query(Conversation.class).single();
    }

    @Override
    public List<Conversation> list(Scope scope, int limit, long offset) {
        return sql.sql("SELECT " + SUMMARY + " FROM conversations WHERE " + OWNER
            + " ORDER BY updated_at DESC,id DESC LIMIT ? OFFSET ?")
            .params(scope.organizationId(), scope.userId(), scope.knowledgeBaseId(), limit, offset)
            .query(Conversation.class).list();
    }

    @Override
    public void delete(Scope scope, UUID thread) {
        if (sql.sql("DELETE FROM conversations WHERE " + OWNER + " AND id=?")
            .params(scope.organizationId(), scope.userId(), scope.knowledgeBaseId(), thread).update() != 1) {
            throw new ResourceUnavailable();
        }
    }

    @Override
    public Turn prepare(Scope scope, UUID thread) {
        // Use only the last question, and only if its answer still has accessible evidence.
        return sql.sql("""
            SELECT t.id,t.revision,CASE WHEN last_reply.source_ids <@ string_to_array(?,',')::uuid[]
                AND EXISTS (SELECT FROM message_citations WHERE message_id=last_reply.id)
                THEN (SELECT left(content,400) FROM messages WHERE conversation_id=t.id AND role='USER'
                      ORDER BY created_at DESC,id DESC LIMIT 1) END AS previous_question
            FROM conversations t LEFT JOIN LATERAL (
                SELECT id,source_ids FROM messages WHERE conversation_id=t.id AND role='ASSISTANT'
                ORDER BY created_at DESC,id DESC LIMIT 1
            ) last_reply ON true
            WHERE t.organization_id=? AND t.user_id=? AND t.knowledge_base_id=? AND t.id=?
            """).params(ids(scope), scope.organizationId(), scope.userId(), scope.knowledgeBaseId(), thread)
            .query(Turn.class).optional().orElseThrow(ResourceUnavailable::new);
    }

    private UUID defaultThread(Scope scope) {
        sql.sql("""
            INSERT INTO conversations (organization_id,user_id,knowledge_base_id,is_default)
            VALUES (?,?,?,true) ON CONFLICT DO NOTHING
            """).params(scope.organizationId(), scope.userId(), scope.knowledgeBaseId()).update();
        return sql.sql("SELECT id FROM conversations WHERE " + OWNER + " AND is_default")
            .params(scope.organizationId(), scope.userId(), scope.knowledgeBaseId()).query(UUID.class).single();
    }

    @Override
    public Reply save(Scope scope, Turn turn, String question, Answer result) {
        UUID thread = turn == null ? defaultThread(scope) : turn.id();
        // Serialize writes only after inference. A deleted or advanced thread cannot accept a stale reply.
        if (sql.sql("""
            UPDATE conversations SET updated_at=clock_timestamp(),revision=revision+1,
                title=coalesce(title,left(?,80))
            WHERE organization_id=? AND user_id=? AND knowledge_base_id=? AND id=?
              AND (is_default AND ? OR revision=?)
            """).params(question.strip().replaceAll("\\s+", " "), scope.organizationId(), scope.userId(),
                scope.knowledgeBaseId(), thread, turn == null, turn == null ? -1L : turn.revision()).update() != 1) {
            throw new Conflict("Conversation changed. Reopen it and try again.");
        }
        UUID message = UUID.randomUUID();
        // A generated answer can incorporate context beyond its quoted citations.
        // Withhold it if any version in the original authorized scope disappears.
        String sources = ids(scope);
        sql.sql("""
            INSERT INTO messages(conversation_id,role,content,created_at) VALUES (?,'USER',?,clock_timestamp())
            """).params(thread, question).update();
        sql.sql("""
            INSERT INTO messages(id,conversation_id,role,content,source_ids,created_at)
            VALUES (?,?,'ASSISTANT',?,string_to_array(?,',')::uuid[],clock_timestamp())
            """).params(message, thread, result.answer(), sources).update();
        if (result.citations().isEmpty()) return new Reply(thread, message, result);
        var verified = sql.sql("""
            WITH saved AS (
                INSERT INTO message_citations(message_id,chunk_id,document_id,page_number,relevance_score,quote)
                SELECT ?,c.id,c.document_id,c.page_number,e.score,e.quote
                FROM jsonb_to_recordset(?::jsonb) AS e("documentId" uuid,"chunkId" uuid,page int,quote text,score float8)
                JOIN document_chunks c ON c.id=e."chunkId" AND c.document_id=e."documentId" AND c.page_number=e.page
                WHERE c.organization_id=? AND length(trim(e.quote))>0 AND strpos(c.content,e.quote)>0
                RETURNING *
            )
            SELECT s.document_id,s.chunk_id,s.page_number AS page,s.quote,s.relevance_score AS score,
                   d.filename AS document_name
            FROM saved s JOIN documents d ON d.id=s.document_id
            WHERE d.organization_id=? AND d.knowledge_base_id=? AND d.status='READY'
            ORDER BY s.relevance_score DESC,s.chunk_id
            """).params(message, json.writeValueAsString(result.citations()), scope.organizationId(),
                scope.organizationId(), scope.knowledgeBaseId()).query(Answer.Citation.class).list();
        if (verified.size() != result.citations().size()) {
            throw new Conflict("Supporting passage is no longer accessible");
        }
        return new Reply(thread, message, new Answer(result.answer(), verified, result.model(),
            result.inputTokens(), result.outputTokens()));
    }

    private static final String VISIBLE = """
        m.conversation_id IN (SELECT id FROM conversations WHERE organization_id=? AND user_id=? AND knowledge_base_id=?)
        AND m.source_ids <@ string_to_array(?,',')::uuid[]
        """;

    private String ids(Scope scope) {
        return scope.documentIds().stream().map(UUID::toString).collect(Collectors.joining(","));
    }

    @Override
    public List<Message> history(Scope scope, UUID thread, int limit, long offset) {
        var owned = sql.sql("SELECT id FROM conversations WHERE " + OWNER
            + (thread == null ? " AND is_default" : " AND id=?"));
        var id = (thread == null
            ? owned.params(scope.organizationId(), scope.userId(), scope.knowledgeBaseId())
            : owned.params(scope.organizationId(), scope.userId(), scope.knowledgeBaseId(), thread))
            .query(UUID.class).optional();
        if (id.isEmpty() && thread == null) return List.of();
        return sql.sql("""
            SELECT m.id,m.role,m.content,m.helpful,m.created_at,
              coalesce((SELECT jsonb_agg(jsonb_build_object('chunkId',c.id,'documentId',d.id,
                    'documentName',d.filename,'page',c.page_number,'quote',coalesce(e.quote,c.content),
                    'score',e.relevance_score) ORDER BY e.relevance_score DESC,c.id)
                FROM message_citations e JOIN document_chunks c ON c.id=e.chunk_id AND c.document_id=e.document_id
                JOIN documents d ON d.id=c.document_id AND d.organization_id=c.organization_id
                WHERE e.message_id=m.id AND d.organization_id=? AND d.knowledge_base_id=? AND d.status='READY'
                  AND e.page_number=c.page_number AND (e.quote IS NULL OR strpos(c.content,e.quote)>0)), '[]') citations
            FROM messages m WHERE m.conversation_id=? AND m.source_ids <@ string_to_array(?,',')::uuid[]
            ORDER BY m.created_at DESC,m.id DESC LIMIT ? OFFSET ?
            """).params(scope.organizationId(), scope.knowledgeBaseId(), id.orElseThrow(ResourceUnavailable::new),
                ids(scope), limit, offset).query((rs, n) -> new Message(rs.getObject("id", UUID.class),
                    rs.getString("role"), rs.getString("content"), rs.getObject("helpful", Boolean.class),
                    rs.getObject("created_at", OffsetDateTime.class),
                    List.of(json.readValue(rs.getString("citations"), Answer.Citation[].class)))).list();
    }

    @Override
    public boolean rate(Scope scope, UUID id, boolean helpful) {
        return sql.sql("UPDATE messages m SET helpful=? WHERE id=? AND role='ASSISTANT' AND " + VISIBLE)
            .params(helpful, id, scope.organizationId(), scope.userId(), scope.knowledgeBaseId(), ids(scope)).update() == 1;
    }

}
