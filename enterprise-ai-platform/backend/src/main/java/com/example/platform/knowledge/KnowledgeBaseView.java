package com.example.platform.knowledge;

import java.util.UUID;

record KnowledgeBaseView(UUID id, UUID organizationId, String name, String description) {}
