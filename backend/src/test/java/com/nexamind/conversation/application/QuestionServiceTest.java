package com.nexamind.conversation.application;

import com.nexamind.analytics.application.port.out.UsageLedger;
import com.nexamind.analytics.domain.TokenPricing;
import com.nexamind.conversation.application.port.out.ConversationStore;
import com.nexamind.document.application.port.in.AuthorizedCorpus;
import com.nexamind.retrieval.application.port.out.RetrievalPort;
import com.nexamind.shared.Conflict;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class QuestionServiceTest {
    @Test
    void changesDuringInferenceInvalidateTheAnswerBeforeSaving() {
        UUID org = UUID.randomUUID(), user = UUID.randomUUID(), base = UUID.randomUUID();
        var access = mock(AuthorizedCorpus.class);
        var provider = mock(RetrievalPort.class);
        var history = mock(ConversationStore.class);
        var original = new AuthorizedCorpus.Scope(org, user, base, List.of(UUID.randomUUID()));
        var revoked = new AuthorizedCorpus.Scope(org, user, base, List.of());
        when(access.authorize(org, base)).thenReturn(original, revoked);
        var service = new QuestionService(access, provider, history, mock(UsageLedger.class), mock(TokenPricing.class),
            new TransactionTemplate(mock(PlatformTransactionManager.class)));
        assertThatThrownBy(() -> service.ask(org, base, "test")).isInstanceOf(Conflict.class);
        verify(provider).ask(new RetrievalPort.Query(original, "test"));
        verifyNoInteractions(history);
    }
}
