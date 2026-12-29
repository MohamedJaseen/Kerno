package com.nexamind.conversation.infrastructure;

import com.nexamind.conversation.application.port.out.ConversationStore;
import com.nexamind.document.application.port.in.AuthorizedCorpus.Scope;
import com.nexamind.conversation.domain.Message;
import com.nexamind.retrieval.domain.Answer;
import com.nexamind.shared.Conflict;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

@Repository
class JdbcConversationStore implements ConversationStore {
    private final JdbcClient sql;
    private final JsonMapper json;

    JdbcConversationStore(JdbcClient sql, JsonMapper json) {
        this.sql = sql;
        this.json = json;
    }

    @Override
    public UUID save(Scope scope, String question, Answer result) {
        sql.sql("""
            INSERT INTO conversations (organization_id,user_id,knowledge_base_id)
            VALUES (?,?,?) ON CONFLICT DO NOTHING
            """).params(scope.organizationId(), scope.userId(), scope.knowledgeBaseId()).update();
        UUID thread = sql.sql("SELECT id FROM conversations WHERE organization_id=? AND user_id=? AND knowledge_base_id=?")
            .params(scope.organizationId(), scope.userId(), scope.knowledgeBaseId()).query(UUID.class).single();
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
        if (!result.citations().isEmpty() && sql.sql("""
            INSERT INTO message_citations(message_id,chunk_id,document_id,page_number,relevance_score)
            SELECT ?,c.id,c.document_id,c.page_number,e.score
            FROM jsonb_to_recordset(?::jsonb) AS e("documentId" uuid,"chunkId" uuid,page int,quote text,score float8)
            JOIN document_chunks c ON c.id=e."chunkId" AND c.document_id=e."documentId" AND c.page_number=e.page
            WHERE c.organization_id=? AND length(trim(e.quote))>0 AND strpos(c.content,e.quote)>0
            """).params(message, json.writeValueAsString(result.citations()), scope.organizationId())
                .update() != result.citations().size()) {
            throw new Conflict("Supporting passage is no longer accessible");
        }
        return message;
    }

    private static final String VISIBLE = """
        m.conversation_id IN (SELECT id FROM conversations WHERE organization_id=? AND user_id=? AND knowledge_base_id=?)
        AND m.source_ids <@ string_to_array(?,',')::uuid[]
        """;

    private String ids(Scope scope) {
        return scope.documentIds().stream().map(UUID::toString).collect(Collectors.joining(","));
    }

    @Override
    public List<Message> history(Scope scope) {
        return sql.sql("SELECT id,role,content,helpful,created_at FROM messages m WHERE " + VISIBLE
            + " ORDER BY created_at DESC, id DESC LIMIT 50")
            .params(scope.organizationId(), scope.userId(), scope.knowledgeBaseId(), ids(scope)).query(Message.class).list();
    }

    @Override
    public boolean rate(Scope scope, UUID id, boolean helpful) {
        return sql.sql("UPDATE messages m SET helpful=? WHERE id=? AND role='ASSISTANT' AND " + VISIBLE)
            .params(helpful, id, scope.organizationId(), scope.userId(), scope.knowledgeBaseId(), ids(scope)).update() == 1;
    }

}
