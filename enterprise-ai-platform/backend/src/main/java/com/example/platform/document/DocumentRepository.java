package com.example.platform.document;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.repository.Repository;

interface DocumentRepository extends Repository<Document, UUID> {

    Optional<Document> findByOrganizationIdAndId(UUID organizationId, UUID documentId);
}
