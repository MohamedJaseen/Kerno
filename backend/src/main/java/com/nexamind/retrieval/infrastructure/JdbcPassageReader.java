package com.nexamind.retrieval.infrastructure;

import com.nexamind.retrieval.application.port.in.SearchDocuments.Result;
import com.nexamind.retrieval.application.port.out.PassageReader;
import com.nexamind.retrieval.application.port.out.SemanticRanking.Match;
import com.nexamind.shared.Conflict;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcPassageReader implements PassageReader {
    private record Passage(UUID chunkId, UUID documentId, String filename, Integer page, String content) {}
    private final JdbcClient sql;

    JdbcPassageReader(JdbcClient sql) { this.sql = sql; }

    @Override
    public List<Result> resolve(UUID org, UUID base, List<Match> matches) {
        var rows = sql.sql("""
            SELECT c.id AS chunk_id, c.document_id, d.filename, c.page_number AS page, c.content
            FROM document_chunks c JOIN documents d
              ON d.id=c.document_id AND d.organization_id=c.organization_id
            WHERE c.organization_id=:org AND d.knowledge_base_id=:base AND d.status='READY'
              AND c.id IN (:chunks) AND c.document_id IN (:docs)
            """).param("org", org).param("base", base)
            .param("chunks", matches.stream().map(Match::chunkId).toList())
            .param("docs", matches.stream().map(Match::documentId).toList())
            .query(Passage.class).list();
        return matches.stream().map(match -> {
            var row = rows.stream().filter(p -> p.chunkId().equals(match.chunkId())
                && p.documentId().equals(match.documentId())).findFirst()
                .orElseThrow(() -> new Conflict("Document changed. Search again."));
            return new Result(row.chunkId(), row.documentId(), row.filename(), row.page(),
                row.content(), match.similarity());
        }).toList();
    }
}
