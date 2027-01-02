package com.nexamind.retrieval.infrastructure;

import com.nexamind.document.application.port.in.AuthorizedCorpus.Scope;
import com.nexamind.retrieval.application.port.out.RetrievalPort;
import com.nexamind.retrieval.domain.RateLimited;
import com.nexamind.shared.DependencyUnavailable;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

interface RetrievalContract {
    enum Outcome { SUCCESS, THROTTLED, TIMEOUT, INVALID, UNSUPPORTED, MISSING_CITATIONS }

    RetrievalPort provider(Outcome outcome, RetrievalPort.Query query);

    private RetrievalPort.Query query() {
        return new RetrievalPort.Query(new Scope(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
            List.of(UUID.randomUUID())), "When is launch?");
    }

    @Test
    default void preservesAuthorizedEvidenceAndUsage() {
        var query = query();
        var answer = provider(Outcome.SUCCESS, query).ask(query);
        assertThat(answer.answer()).contains("August");
        assertThat(answer.inputTokens()).isEqualTo(15);
        assertThat(answer.outputTokens()).isEqualTo(2);
        assertThat(answer.citations()).singleElement().satisfies(c -> {
            assertThat(c.documentId()).isEqualTo(query.scope().documentIds().getFirst());
            assertThat(c.page()).isEqualTo(3);
            assertThat(c.quote()).isEqualTo("August");
        });
    }

    @Test
    default void distinguishesQuotaFromInvalidOrUnavailableDependencies() {
        var query = query();
        assertThatThrownBy(() -> provider(Outcome.THROTTLED, query).ask(query))
            .isInstanceOf(RateLimited.class);
        for (var outcome : List.of(Outcome.TIMEOUT, Outcome.INVALID, Outcome.MISSING_CITATIONS)) {
            assertThatThrownBy(() -> provider(outcome, query).ask(query)).isInstanceOf(DependencyUnavailable.class);
        }
    }

    @Test
    default void unsupportedAnswersAreWithheld() {
        var query = query();
        var answer = provider(Outcome.UNSUPPORTED, query).ask(query);
        assertThat(answer.citations()).isEmpty();
        assertThat(answer.answer()).isEqualTo("I could not find sufficient information in the uploaded documents.");
    }

    @Test
    default void preservesCancellation() {
        var query = query();
        var adapter = provider(Outcome.SUCCESS, query);
        try {
            Thread.currentThread().interrupt();
            assertThatThrownBy(() -> adapter.ask(query)).isInstanceOf(DependencyUnavailable.class);
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
    }
}
