package com.nexamind.conversation.application;

import com.nexamind.analytics.application.port.out.UsageLedger;
import com.nexamind.analytics.domain.TokenPricing;
import com.nexamind.analytics.domain.Usage;
import com.nexamind.conversation.domain.Message;
import com.nexamind.conversation.domain.Conversation;
import com.nexamind.retrieval.domain.Answer;
import com.nexamind.shared.Results;
import org.springframework.data.domain.Pageable;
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
    private record Prepared(AuthorizedCorpus.Scope scope, ConversationStore.Turn turn) {}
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
    public Conversation create(UUID org, UUID base, String title) {
        return transactions.execute(s -> conversations.create(corpus.authorize(org, base), title));
    }

    @Override
    public Results<Conversation> list(UUID org, UUID base, Pageable page) {
        return transactions.execute(s -> slice(conversations.list(corpus.authorize(org, base),
            page.getPageSize() + 1, page.getOffset()), page));
    }

    @Override
    public void delete(UUID org, UUID base, UUID thread) {
        transactions.executeWithoutResult(s -> conversations.delete(corpus.authorize(org, base), thread));
    }

    @Override
    public Reply ask(UUID org, UUID base, UUID thread, String question) {
        var prepared = transactions.execute(s -> {
            var authorized = corpus.authorize(org, base);
            return new Prepared(authorized, thread == null ? null : conversations.prepare(authorized, thread));
        });
        var scope = prepared.scope();
        var turn = prepared.turn();
        // Never hold a database connection while waiting for an inference provider.
        var answer = scope.documentIds().isEmpty() ? new Answer(Answer.UNAVAILABLE, List.of(), "none", 0, 0)
            : retrieval.ask(new RetrievalPort.Query(scope, question, turn == null ? null : turn.previousQuestion()));
        return transactions.execute(status -> {
            if (!scope.equals(corpus.authorize(org, base))) throw new Conflict("Document access changed. Ask again.");
            if (answer.citations().stream().anyMatch(c -> !scope.documentIds().contains(c.documentId()))) {
                throw new Conflict("Supporting passage is no longer accessible");
            }
            var reply = conversations.save(scope, turn, question, answer);
            usage.record(scope, answer.inputTokens(), answer.outputTokens(),
                pricing.estimate(answer.inputTokens(), answer.outputTokens()));
            return reply;
        });
    }

    @Override
    public List<Message> history(UUID org, UUID base) {
        return transactions.execute(s -> conversations.history(corpus.authorize(org, base), null, 50, 0));
    }

    @Override
    public Results<Message> messages(UUID org, UUID base, UUID thread, Pageable page) {
        return transactions.execute(s -> slice(conversations.history(corpus.authorize(org, base), thread,
            page.getPageSize() + 1, page.getOffset()), page));
    }

    private static <T> Results<T> slice(List<T> rows, Pageable page) {
        int size = page.getPageSize();
        return new Results<>(rows.subList(0, Math.min(size, rows.size())), page.getPageNumber(), size, rows.size() > size);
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
