package com.nexamind.document.infrastructure;

import com.nexamind.document.application.port.out.ObjectStoragePort;
import com.nexamind.shared.DependencyUnavailable;
import java.util.HashMap;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.exception.ApiCallTimeoutException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.*;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class S3ObjectStorageTest implements ObjectStorageContract {
    @Override
    public ObjectStoragePort storage() {
        var client = mock(S3Client.class);
        var objects = new HashMap<String, byte[]>();
        when(client.putObject(any(PutObjectRequest.class), any(RequestBody.class))).thenAnswer(call -> {
            PutObjectRequest request = call.getArgument(0);
            RequestBody body = call.getArgument(1);
            try (var stream = body.contentStreamProvider().newStream()) {
                objects.put(request.key(), stream.readAllBytes());
            }
            return PutObjectResponse.builder().build();
        });
        when(client.getObjectAsBytes(any(GetObjectRequest.class))).thenAnswer(call -> {
            GetObjectRequest request = call.getArgument(0);
            byte[] value = objects.get(request.key());
            if (value == null) throw NoSuchKeyException.builder().build();
            return ResponseBytes.fromByteArray(GetObjectResponse.builder().build(), value);
        });
        when(client.deleteObject(any(DeleteObjectRequest.class))).thenAnswer(call -> {
            DeleteObjectRequest request = call.getArgument(0);
            objects.remove(request.key());
            return DeleteObjectResponse.builder().build();
        });
        return new S3ObjectStorage(client, "originals");
    }

    @Test
    void normalizesTimeouts() {
        var client = mock(S3Client.class);
        when(client.getObjectAsBytes(any(GetObjectRequest.class))).thenThrow(ApiCallTimeoutException.create(5));
        assertThatThrownBy(() -> new S3ObjectStorage(client, "originals").get("org/object"))
            .isInstanceOf(DependencyUnavailable.class).hasCauseInstanceOf(ApiCallTimeoutException.class);
    }
}
