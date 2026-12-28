package com.example.platform.knowledge;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface KnowledgeBaseRepository extends Repository<KnowledgeBase, UUID> {
    KnowledgeBase save(KnowledgeBase base);

    Optional<KnowledgeBase> findByOrganizationIdAndId(UUID organizationId, UUID id);

    Slice<KnowledgeBase> findByOrganizationIdOrderByCreatedAtDescIdAsc(UUID organizationId, Pageable page);

    @Modifying
    @Query("delete from KnowledgeBase k where k.organizationId = :organizationId and k.id = :id")
    int deleteInOrganization(UUID organizationId, UUID id);
}
