package com.nexamind.document.application;

import com.nexamind.audit.application.port.out.AuditLogPort;
import com.nexamind.authorization.application.port.in.AuthorizationPolicy;
import com.nexamind.document.application.port.out.DocumentReader;
import com.nexamind.document.application.port.out.DocumentWriter;
import com.nexamind.document.domain.Upload;
import com.nexamind.identity.application.port.in.CurrentUser;
import com.nexamind.shared.PermissionDenied;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class DocumentLibraryTest {
    private final UUID org = UUID.randomUUID(), base = UUID.randomUUID(), actor = UUID.randomUUID();
    private final AuthorizationPolicy access = mock(AuthorizationPolicy.class);
    private final DocumentWriter documents = mock(DocumentWriter.class);
    private final OriginalUpload storage = mock(OriginalUpload.class);
    private final DocumentLibrary library;

    DocumentLibraryTest() {
        CurrentUser current = mock(CurrentUser.class);
        when(current.requireId()).thenReturn(actor);
        library = new DocumentLibrary(current, access, mock(DocumentReader.class), documents, storage,
            mock(AuditLogPort.class), new Upload.Limit(100));
    }

    @Test
    void sameFilenameGetsDistinctTenantScopedStorageKeys() {
        for (int i = 0; i < 2; i++) library.upload(org, base, "team.txt", new byte[]{65});
        var keys = ArgumentCaptor.forClass(String.class);
        verify(storage, times(2)).stage(keys.capture(), any());
        assertThat(keys.getAllValues()).doesNotHaveDuplicates().allSatisfy(key -> {
            assertThat(key).startsWith(org + "/" + base + "/").doesNotContain("team.txt");
            UUID id = UUID.fromString(key.substring(key.lastIndexOf('/') + 1));
            verify(documents).enqueue(org, id);
        });
    }

    @Test
    void permissionsAreCheckedBeforeUploadAndDeletion() {
        doThrow(new PermissionDenied("Admin required")).when(access).requireAdmin(org, actor);
        assertThatThrownBy(() -> library.upload(org, base, "team.txt", new byte[]{65}))
            .isInstanceOf(PermissionDenied.class);
        assertThatThrownBy(() -> library.delete(org, UUID.randomUUID())).isInstanceOf(PermissionDenied.class);
        verifyNoInteractions(storage, documents);
    }

    @Test
    void traversalIsRejectedBeforeAnyWrite() {
        assertThatThrownBy(() -> library.upload(org, base, "../team.txt", new byte[]{65}))
            .isInstanceOf(Upload.Invalid.class);
        verifyNoInteractions(storage, documents);
    }
}
