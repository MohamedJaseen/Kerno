package com.example.platform.question;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import com.example.platform.document.AuthorizedCorpus.Scope;
import com.example.platform.shared.Conflict;

@Repository
class JdbcConversationStore implements ConversationStore {
    private final JdbcClient sql;
    private final BigDecimal inputRate;
    private final BigDecimal outputRate;

    JdbcConversationStore(JdbcClient sql, @Value("${INPUT_USD_PER_MILLION:0}") BigDecimal inputRate,
                          @Value("${OUTPUT_USD_PER_MILLION:0}") BigDecimal outputRate) {
        this.sql = sql;
        this.inputRate = inputRate;
        this.outputRate = outputRate;
    }

    @Override
    public UUID save(Scope scope, String question, RetrievalPort.Answer result) {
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
        for (var cite : result.citations()) {
            if (!scope.documentIds().contains(cite.documentId()) || cite.quote() == null || cite.quote().isBlank()
                || sql.sql("""
                    INSERT INTO message_citations(message_id,chunk_id,document_id,page_number,relevance_score)
                    SELECT ?,id,document_id,page_number,? FROM document_chunks
                    WHERE organization_id=? AND document_id=? AND id=? AND page_number=? AND strpos(content,?)>0
                    """).params(message, cite.score(), scope.organizationId(), cite.documentId(), cite.chunkId(),
                        cite.page(), cite.quote()).update() != 1) {
                throw new Conflict("Supporting passage is no longer accessible");
            }
        }
        BigDecimal cost = inputRate.multiply(BigDecimal.valueOf(result.inputTokens()))
            .add(outputRate.multiply(BigDecimal.valueOf(result.outputTokens()))).movePointLeft(6);
        sql.sql("""
            INSERT INTO usage_records(organization_id,user_id,operation,input_tokens,output_tokens,estimated_cost)
            VALUES (?,?,'QUESTION',?,?,?)
            """).params(scope.organizationId(), scope.userId(), result.inputTokens(), result.outputTokens(), cost).update();
        return message;
    }

    private static final String VISIBLE = """
        m.conversation_id IN (SELECT id FROM conversations WHERE knowledge_base_id=?)
        AND m.source_ids <@ string_to_array(?,',')::uuid[]
        """;

    private String ids(Scope scope) {
        return scope.documentIds().stream().map(UUID::toString).collect(Collectors.joining(","));
    }

    @Override
    public List<Message> history(Scope scope) {
        return sql.sql("SELECT id,role,content,helpful,created_at FROM messages m WHERE " + VISIBLE
            + " ORDER BY created_at DESC LIMIT 50").params(scope.knowledgeBaseId(), ids(scope)).query(Message.class).list();
    }

    @Override
    public boolean rate(Scope scope, UUID id, boolean helpful) {
        return sql.sql("UPDATE messages m SET helpful=? WHERE id=? AND role='ASSISTANT' AND " + VISIBLE)
            .params(helpful, id, scope.knowledgeBaseId(), ids(scope)).update() == 1;
    }

    @Override
    public Usage usage() {
        return sql.sql("""
            SELECT count(*) questions,coalesce(sum(input_tokens),0) input_tokens,
                   coalesce(sum(output_tokens),0) output_tokens,coalesce(sum(estimated_cost),0) estimated_cost
            FROM usage_records WHERE operation='QUESTION'
            """).query(Usage.class).single();
    }
}
