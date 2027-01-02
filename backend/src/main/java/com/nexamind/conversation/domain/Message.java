package com.nexamind.conversation.domain;

import com.nexamind.retrieval.domain.Answer.Citation;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record Message(UUID id, String role, String content, Boolean helpful, OffsetDateTime createdAt,
                      List<Citation> citations) {}
