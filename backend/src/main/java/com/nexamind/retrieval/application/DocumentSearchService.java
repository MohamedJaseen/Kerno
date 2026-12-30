package com.nexamind.retrieval.application;

import com.nexamind.document.application.port.in.AuthorizedCorpus;
import com.nexamind.retrieval.application.port.in.SearchDocuments;
import com.nexamind.retrieval.application.port.out.PassageReader;
import com.nexamind.retrieval.application.port.out.SemanticRanking;
import com.nexamind.shared.Conflict;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@ConditionalOnProperty(name = "nexamind.pipeline.enabled", havingValue = "true")
class DocumentSearchService implements SearchDocuments {
    private final AuthorizedCorpus corpus;
    private final SemanticRanking ranking;
    private final PassageReader passages;
    private final TransactionTemplate transactions;

    DocumentSearchService(AuthorizedCorpus corpus, SemanticRanking ranking, PassageReader passages,
                          TransactionTemplate transactions) {
        this.corpus = corpus;
        this.ranking = ranking;
        this.passages = passages;
        this.transactions = transactions;
    }

    @Override
    public Response search(UUID org, UUID base, String query) {
        var scope = corpus.authorize(org, base);
        if (scope.documentIds().isEmpty()) return new Response(List.of());
        var matches = ranking.rank(scope, query.strip());
        // Recheck grants in the transaction that reads the text, after the remote call.
        return transactions.execute(status -> {
            if (!scope.equals(corpus.authorize(org, base))
                || matches.stream().anyMatch(m -> !scope.documentIds().contains(m.documentId()))) {
                throw new Conflict("Document access changed. Search again.");
            }
            return new Response(matches.isEmpty() ? List.of() : passages.resolve(org, base, matches));
        });
    }
}
