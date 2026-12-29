package com.nexamind.knowledgebase.infrastructure;

import com.nexamind.knowledgebase.application.port.out.KnowledgeBaseRepository;
import com.nexamind.knowledgebase.domain.KnowledgeBaseView;
import com.nexamind.shared.Conflict;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface JpaKnowledgeBases extends Repository<KnowledgeBase, UUID>, KnowledgeBaseRepository {
    default KnowledgeBaseView create(UUID org, UUID actor, String name, String description) {
        return save(new KnowledgeBase(org, actor, name, description)).view();
    }

    default Slice<KnowledgeBaseView> list(UUID org, Pageable page) {
        return findByOrganizationIdOrderByCreatedAtDescIdAsc(org, page).map(KnowledgeBase::view);
    }

    default Optional<KnowledgeBaseView> find(UUID org, UUID id) {
        return findByOrganizationIdAndId(org, id).map(KnowledgeBase::view);
    }

    default Optional<KnowledgeBaseView> update(UUID org, UUID id, String name, String description) {
        return findByOrganizationIdAndId(org, id).map(row -> {
            row.update(name, description);
            return row.view();
        });
    }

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
