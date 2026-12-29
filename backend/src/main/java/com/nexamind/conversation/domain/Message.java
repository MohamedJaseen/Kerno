package com.nexamind.conversation.domain;

import java.time.OffsetDateTime;
import java.util.UUID;

public record Message(UUID id, String role, String content, Boolean helpful, OffsetDateTime createdAt) {}
