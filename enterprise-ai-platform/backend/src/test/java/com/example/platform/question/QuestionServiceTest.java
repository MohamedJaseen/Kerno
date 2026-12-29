package com.example.platform.question;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import com.example.platform.document.AuthorizedCorpus;
import com.example.platform.question.domain.TokenPricing;
import com.example.platform.shared.Conflict;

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
