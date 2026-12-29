package com.nexamind.knowledgebase.application.port.out;

import com.nexamind.knowledgebase.domain.KnowledgeBaseView;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;

public interface KnowledgeBaseRepository {
    KnowledgeBaseView create(UUID org, UUID actor, String name, String description);
    Optional<KnowledgeBaseView> find(UUID org, UUID id);
    Slice<KnowledgeBaseView> list(UUID org, Pageable page);
    Optional<KnowledgeBaseView> update(UUID org, UUID id, String name, String description);
    boolean deleteEmpty(UUID organizationId, UUID id);
}
