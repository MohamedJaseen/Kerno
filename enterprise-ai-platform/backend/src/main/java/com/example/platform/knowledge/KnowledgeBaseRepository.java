package com.example.platform.knowledge;

import java.util.Optional;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import com.example.platform.shared.Conflict;

interface KnowledgeBaseRepository extends Repository<KnowledgeBase, UUID> {
    KnowledgeBase save(KnowledgeBase base);

    Optional<KnowledgeBase> findByOrganizationIdAndId(UUID organizationId, UUID id);

    Slice<KnowledgeBase> findByOrganizationIdOrderByCreatedAtDescIdAsc(UUID organizationId, Pageable page);

    @Modifying
    @Query("delete from KnowledgeBase k where k.organizationId = :organizationId and k.id = :id")
    int deleteInOrganization(UUID organizationId, UUID id);

    default boolean deleteEmpty(UUID organizationId, UUID id) {
        try {
            // The documents FK also protects against concurrent uploads.
            return deleteInOrganization(organizationId, id) == 1;
        } catch (DataIntegrityViolationException ex) {
            throw new Conflict("Knowledge base is not empty");
        }
    }
}
