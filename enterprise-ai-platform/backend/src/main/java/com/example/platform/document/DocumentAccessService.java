package com.example.platform.document;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.platform.security.AuthorizationPolicy;
import com.example.platform.shared.ResourceUnavailable;

@Service
public class DocumentAccessService {

    private final DocumentRepository documents;
    private final AuthorizationPolicy organizationAccess;

    public DocumentAccessService(
        DocumentRepository documents,
        AuthorizationPolicy organizationAccess
    ) {
        this.documents = documents;
        this.organizationAccess = organizationAccess;
    }

    @Transactional(readOnly = true)
    public Document getDocument(UUID organizationId, UUID authenticatedUserId, UUID documentId) {
        organizationAccess.requireActiveMembership(organizationId, authenticatedUserId);

        return documents
            .findByOrganizationIdAndId(organizationId, documentId)
            .orElseThrow(ResourceUnavailable::new);
    }
}
