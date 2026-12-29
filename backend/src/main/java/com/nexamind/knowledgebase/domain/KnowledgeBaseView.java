package com.nexamind.knowledgebase.domain;

import java.util.UUID;

public record KnowledgeBaseView(UUID id, UUID organizationId, String name, String description) {}
