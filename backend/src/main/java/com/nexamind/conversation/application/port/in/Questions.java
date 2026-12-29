package com.nexamind.conversation.application.port.in;

import com.nexamind.analytics.domain.Usage;
import com.nexamind.conversation.domain.Message;
import com.nexamind.retrieval.domain.Answer;
import java.util.List;
import java.util.UUID;

public interface Questions {
    record Reply(UUID messageId, Answer result) {}
    Reply ask(UUID org, UUID base, String question);
    List<Message> history(UUID org, UUID base);
    void rate(UUID org, UUID base, UUID message, boolean helpful);
    Usage usage(UUID org, UUID base);
}
