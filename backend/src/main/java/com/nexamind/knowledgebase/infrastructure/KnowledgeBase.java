package com.nexamind.knowledgebase.infrastructure;

import com.nexamind.knowledgebase.domain.KnowledgeBaseView;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.DynamicUpdate;

@Entity
@DynamicUpdate
@Table(name = "knowledge_bases")
class KnowledgeBase {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(name = "organization_id", updatable = false)
    private UUID organizationId;
    @Column(name = "created_by", updatable = false)
    private UUID createdBy;
    @Column(name = "created_at", insertable = false, updatable = false)
    private OffsetDateTime createdAt;
    private String name;
    private String description;

    protected KnowledgeBase() {}

    KnowledgeBase(UUID organizationId, UUID actor, String name, String description) {
        this.organizationId = organizationId;
        this.createdBy = actor;
        update(name, description);
    }

    void update(String name, String description) {
        if (name != null) {
            this.name = name.strip();
        }
        if (description != null) {
            this.description = description.isBlank() ? null : description.strip();
        }
    }

    KnowledgeBaseView view() {
        return new KnowledgeBaseView(id, organizationId, name, description);
    }
}
