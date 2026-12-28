package com.example.platform.document;

import java.net.URI;
import java.time.Duration;
import java.util.function.Supplier;

import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;

import com.example.platform.shared.DependencyUnavailable;

@Component
@ConditionalOnProperty(name = "nexamind.pipeline.enabled", havingValue = "true")
class S3ObjectStorage implements ObjectStoragePort {
    private final S3Client client;
    private final String bucket;

    S3ObjectStorage(@Value("${S3_ENDPOINT}") URI endpoint, @Value("${S3_BUCKET}") String bucket,
                    @Value("${S3_ACCESS_KEY}") String key, @Value("${S3_SECRET_KEY}") String secret,
                    @Value("${S3_CREATE_BUCKET:false}") boolean create) {
        this.bucket = bucket;
        client = S3Client.builder().region(Region.US_EAST_1).endpointOverride(endpoint).forcePathStyle(true)
            .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(key, secret)))
            .overrideConfiguration(c -> c.apiCallTimeout(Duration.ofSeconds(30))
                .apiCallAttemptTimeout(Duration.ofSeconds(12))).build();
        if (create) {
            try {
                client.headBucket(b -> b.bucket(bucket));
            } catch (NoSuchBucketException missing) {
                client.createBucket(b -> b.bucket(bucket));
            }
        }
    }

    @Override
    public void put(String key, byte[] bytes, String mime) {
        execute(() -> client.putObject(b -> b.bucket(bucket).key(key).contentType(mime), RequestBody.fromBytes(bytes)));
    }

    @Override
    public byte[] get(String key) {
        return execute(() -> client.getObjectAsBytes(b -> b.bucket(bucket).key(key)).asByteArray());
    }

    @Override
    public void delete(String key) {
        execute(() -> client.deleteObject(b -> b.bucket(bucket).key(key)));
    }

    private <T> T execute(Supplier<T> operation) {
        try {
            return operation.get();
        } catch (SdkException failure) {
            throw new DependencyUnavailable(failure);
        }
    }

    @PreDestroy
    void close() { client.close(); }
}
