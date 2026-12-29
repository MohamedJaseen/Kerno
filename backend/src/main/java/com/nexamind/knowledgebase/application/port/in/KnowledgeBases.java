package com.nexamind.knowledgebase.application.port.in;

import com.nexamind.knowledgebase.domain.KnowledgeBaseView;
import com.nexamind.shared.Results;
import java.util.UUID;
import org.springframework.data.domain.Pageable;

public interface KnowledgeBases {
    KnowledgeBaseView create(UUID organizationId, String name, String description);
    Results<KnowledgeBaseView> list(UUID organizationId, Pageable page);
    KnowledgeBaseView get(UUID organizationId, UUID id);
    KnowledgeBaseView update(UUID organizationId, UUID id, String name, String description);
    void delete(UUID organizationId, UUID id);
}
