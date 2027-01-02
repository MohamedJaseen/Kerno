package com.nexamind.conversation.domain;

import java.time.OffsetDateTime;
import java.util.UUID;

public record Conversation(UUID id, String title, OffsetDateTime createdAt, OffsetDateTime updatedAt) {}
