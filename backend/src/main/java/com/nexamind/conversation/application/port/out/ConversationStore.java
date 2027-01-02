package com.nexamind.conversation.application.port.out;

import com.nexamind.document.application.port.in.AuthorizedCorpus.Scope;
import com.nexamind.conversation.domain.Message;
import com.nexamind.conversation.domain.Conversation;
import com.nexamind.conversation.application.port.in.Questions.Reply;
import com.nexamind.retrieval.domain.Answer;
import java.util.List;
import java.util.UUID;

public interface ConversationStore {
    record Turn(UUID id, long revision, String previousQuestion) {}
    Conversation create(Scope scope, String title);
    List<Conversation> list(Scope scope, int limit, long offset);
    void delete(Scope scope, UUID thread);
    Turn prepare(Scope scope, UUID thread);
    Reply save(Scope scope, Turn turn, String question, Answer result);
    List<Message> history(Scope scope, UUID thread, int limit, long offset);
    boolean rate(Scope scope, UUID id, boolean helpful);
}
