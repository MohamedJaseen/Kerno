package com.nexamind.retrieval.application;

import com.nexamind.document.application.port.in.AuthorizedCorpus;
import com.nexamind.document.application.port.in.AuthorizedCorpus.Scope;
import com.nexamind.retrieval.application.port.out.PassageReader;
import com.nexamind.retrieval.application.port.out.SemanticRanking;
import com.nexamind.shared.Conflict;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class DocumentSearchServiceTest {
    private final UUID org = UUID.randomUUID(), base = UUID.randomUUID(), user = UUID.randomUUID();
    private final Scope empty = new Scope(org, user, base, List.of());
    private final Scope granted = new Scope(org, user, base, List.of(UUID.randomUUID()));
    private final AuthorizedCorpus access = mock(AuthorizedCorpus.class);
    private final SemanticRanking ranking = mock(SemanticRanking.class);
    private final PassageReader passages = mock(PassageReader.class);
    private final DocumentSearchService search = new DocumentSearchService(access, ranking, passages,
        new TransactionTemplate(mock(PlatformTransactionManager.class)));

    @Test
    void noReadableDocumentsSkipsInference() {
        when(access.authorize(org, base)).thenReturn(empty);
        assertThat(search.search(org, base, "leave").results()).isEmpty();
        verifyNoInteractions(ranking, passages);
    }

    @Test
    void revokedGrantDuringRankingPreventsReadingText() {
        when(access.authorize(org, base)).thenReturn(granted, empty);
        when(ranking.rank(granted, "leave")).thenReturn(List.of(
            new SemanticRanking.Match(UUID.randomUUID(), granted.documentIds().getFirst(), .8)));
        assertThatThrownBy(() -> search.search(org, base, "leave")).isInstanceOf(Conflict.class);
        verifyNoInteractions(passages);
    }

    @Test
    void outOfScopeMatchesNeverReachTheReader() {
        when(access.authorize(org, base)).thenReturn(granted);
        when(ranking.rank(granted, "leave")).thenReturn(List.of(
            new SemanticRanking.Match(UUID.randomUUID(), UUID.randomUUID(), .9)));
        assertThatThrownBy(() -> search.search(org, base, "leave")).isInstanceOf(Conflict.class);
        verifyNoInteractions(passages);
    }
}
