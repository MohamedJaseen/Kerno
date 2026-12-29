package com.nexamind.document.infrastructure;

import com.nexamind.document.application.port.out.ObjectStoragePort;
import com.nexamind.shared.DependencyUnavailable;
import java.util.function.Supplier;
import software.amazon.awssdk.core.exception.AbortedException;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

class S3ObjectStorage implements ObjectStoragePort {
    private final S3Client client;
    private final String bucket;

    S3ObjectStorage(S3Client client, String bucket) {
        this.client = client;
        this.bucket = bucket;
    }

    @Override
    public void put(String key, byte[] bytes, String mime) {
        execute(() -> client.putObject(PutObjectRequest.builder().bucket(bucket).key(key).contentType(mime).build(),
            RequestBody.fromBytes(bytes)));
    }

    @Override
    public byte[] get(String key) {
        return execute(() -> client.getObjectAsBytes(GetObjectRequest.builder().bucket(bucket).key(key).build())
            .asByteArray());
    }

    @Override
    public void delete(String key) {
        execute(() -> client.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(key).build()));
    }

    private <T> T execute(Supplier<T> operation) {
        if (Thread.currentThread().isInterrupted()) throw new DependencyUnavailable(new InterruptedException());
        try {
            return operation.get();
        } catch (SdkException failure) {
            if (failure instanceof AbortedException && failure.getCause() instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new DependencyUnavailable(failure);
        }
    }
}
