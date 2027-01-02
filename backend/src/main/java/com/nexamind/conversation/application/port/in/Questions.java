package com.nexamind.conversation.application.port.in;

import com.nexamind.analytics.domain.Usage;
import com.nexamind.conversation.domain.Message;
import com.nexamind.conversation.domain.Conversation;
import com.nexamind.shared.Results;
import org.springframework.data.domain.Pageable;
import com.nexamind.retrieval.domain.Answer;
import java.util.List;
import java.util.UUID;

public interface Questions {
    record Reply(UUID conversationId, UUID messageId, Answer result) {}
    Conversation create(UUID org, UUID base, String title);
    Results<Conversation> list(UUID org, UUID base, Pageable page);
    void delete(UUID org, UUID base, UUID thread);
    Reply ask(UUID org, UUID base, UUID thread, String question);
    default Reply ask(UUID org, UUID base, String question) { return ask(org, base, null, question); }
    Results<Message> messages(UUID org, UUID base, UUID thread, Pageable page);
    List<Message> history(UUID org, UUID base);
    void rate(UUID org, UUID base, UUID message, boolean helpful);
    Usage usage(UUID org, UUID base);
}
