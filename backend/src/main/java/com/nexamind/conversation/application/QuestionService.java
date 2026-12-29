package com.nexamind.conversation.application;

import com.nexamind.analytics.application.port.out.UsageLedger;
import com.nexamind.analytics.domain.TokenPricing;
import com.nexamind.analytics.domain.Usage;
import com.nexamind.conversation.domain.Message;
import com.nexamind.conversation.application.port.in.Questions;
import com.nexamind.conversation.application.port.out.ConversationStore;
import com.nexamind.document.application.port.in.AuthorizedCorpus;
import com.nexamind.retrieval.application.port.out.RetrievalPort;
import com.nexamind.shared.Conflict;
import com.nexamind.shared.ResourceUnavailable;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@ConditionalOnProperty(name = "nexamind.pipeline.enabled", havingValue = "true")
class QuestionService implements Questions {
    private final AuthorizedCorpus corpus;
    private final RetrievalPort retrieval;
    private final ConversationStore conversations;
    private final UsageLedger usage;
    private final TokenPricing pricing;
    private final TransactionTemplate transactions;

    QuestionService(AuthorizedCorpus corpus, RetrievalPort retrieval, ConversationStore conversations,
                    UsageLedger usage, TokenPricing pricing, TransactionTemplate transactions) {
        this.corpus = corpus;
        this.retrieval = retrieval;
        this.conversations = conversations;
        this.usage = usage;
        this.pricing = pricing;
        this.transactions = transactions;
    }

    @Override
    public Reply ask(UUID org, UUID base, String question) {
        var scope = corpus.authorize(org, base);
        if (scope.documentIds().isEmpty()) throw new Conflict("No readable documents are ready");
        // Never hold a database connection while waiting for an inference provider.
        var answer = retrieval.ask(new RetrievalPort.Query(scope, question));
        return transactions.execute(status -> {
            if (!scope.equals(corpus.authorize(org, base))) throw new Conflict("Document access changed. Ask again.");
            if (answer.citations().stream().anyMatch(c -> !scope.documentIds().contains(c.documentId()))) {
                throw new Conflict("Supporting passage is no longer accessible");
            }
            UUID message = conversations.save(scope, question, answer);
            usage.record(scope, answer.inputTokens(), answer.outputTokens(),
                pricing.estimate(answer.inputTokens(), answer.outputTokens()));
            return new Reply(message, answer);
        });
    }

    @Override
    public List<Message> history(UUID org, UUID base) {
        return transactions.execute(s -> conversations.history(corpus.authorize(org, base)));
    }

    @Override
    public void rate(UUID org, UUID base, UUID message, boolean helpful) {
        transactions.executeWithoutResult(s -> {
            if (!conversations.rate(corpus.authorize(org, base), message, helpful)) throw new ResourceUnavailable();
        });
    }

    @Override
    public Usage usage(UUID org, UUID base) {
        return transactions.execute(s -> usage.totals(corpus.authorize(org, base)));
    }
}
