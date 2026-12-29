package com.nexamind.conversation.application.port.out;

import com.nexamind.document.application.port.in.AuthorizedCorpus.Scope;
import com.nexamind.conversation.domain.Message;
import com.nexamind.retrieval.domain.Answer;
import java.util.List;
import java.util.UUID;

public interface ConversationStore {
    UUID save(Scope scope, String question, Answer result);
    List<Message> history(Scope scope);
    boolean rate(Scope scope, UUID id, boolean helpful);
}
