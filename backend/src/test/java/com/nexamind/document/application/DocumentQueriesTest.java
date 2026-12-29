package com.nexamind.document.application;

import com.nexamind.document.domain.Entry;

import com.nexamind.audit.application.port.out.AuditLogPort;
import com.nexamind.authorization.application.port.in.AuthorizationPolicy;
import com.nexamind.document.application.port.out.DocumentReader;
import com.nexamind.document.application.port.out.OriginalReader;
import com.nexamind.identity.application.port.in.CurrentUser;
import com.nexamind.shared.ResourceUnavailable;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DocumentQueriesTest {
    private final CurrentUser current = mock(CurrentUser.class);
    private final AuthorizationPolicy access = mock(AuthorizationPolicy.class);
    private final DocumentReader documents = mock(DocumentReader.class);
    private final OriginalReader storage = mock(OriginalReader.class);
    private final DocumentQueries queries = new DocumentQueries(current, access, documents, storage, mock(AuditLogPort.class));
    private final UUID org = UUID.randomUUID(), actor = UUID.randomUUID(), id = UUID.randomUUID();

    @Test
    void authorizesTheAuthenticatedActorBeforeReadingMetadata() {
        when(current.requireId()).thenReturn(actor);
        var entry = mock(Entry.class);
        when(documents.find(org, id)).thenReturn(entry);
        assertSame(entry, queries.get(org, id));
        var calls = inOrder(access, documents);
        calls.verify(access).requireActiveMembership(org, actor);
        calls.verify(documents).find(org, id);
    }

    @Test
    void inaccessibleDocumentNeverReachesStorage() {
        when(current.requireId()).thenReturn(actor);
        when(documents.find(org, id)).thenThrow(new ResourceUnavailable());
        assertThrows(ResourceUnavailable.class, () -> queries.download(org, id));
        verifyNoInteractions(storage);
    }
}
