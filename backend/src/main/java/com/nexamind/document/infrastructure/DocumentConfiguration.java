package com.nexamind.document.infrastructure;

import com.nexamind.document.application.port.out.ObjectStoragePort;
import com.nexamind.document.domain.Upload;
import com.nexamind.ingestion.application.port.out.EventPublisher;
import com.nexamind.ingestion.infrastructure.RabbitPublisher;
import com.rabbitmq.client.ConnectionFactory;
import java.net.URI;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.util.unit.DataSize;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import tools.jackson.databind.json.JsonMapper;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "nexamind.pipeline.enabled", havingValue = "true")
class DocumentConfiguration {
    @Bean
    Upload.Limit uploadLimit(@Value("${spring.servlet.multipart.max-file-size}") String size) {
        return new Upload.Limit(DataSize.parse(size).toBytes());
    }

    @Bean
    @ConditionalOnProperty(name = "nexamind.storage", havingValue = "s3", matchIfMissing = true)
    S3Client s3Client(@Value("${S3_ENDPOINT}") URI endpoint, @Value("${S3_ACCESS_KEY}") String key,
                      @Value("${S3_SECRET_KEY}") String secret) {
        if (endpoint.getHost() == null || endpoint.getUserInfo() != null || endpoint.getQuery() != null
                || endpoint.getFragment() != null || !java.util.Set.of("http", "https").contains(endpoint.getScheme())
                || key.isBlank() || secret.isBlank()) {
            throw new IllegalArgumentException("Invalid object store endpoint or credentials");
        }
        return S3Client.builder().region(Region.US_EAST_1).endpointOverride(endpoint).forcePathStyle(true)
            .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(key, secret)))
            .overrideConfiguration(c -> c.apiCallTimeout(Duration.ofSeconds(30))
                .apiCallAttemptTimeout(Duration.ofSeconds(12))).build();
    }

    @Bean
    @ConditionalOnProperty(name = "nexamind.storage", havingValue = "s3", matchIfMissing = true)
    ObjectStoragePort originals(S3Client client, @Value("${S3_BUCKET}") String bucket,
                                @Value("${S3_CREATE_BUCKET:false}") boolean create) {
        if (bucket.isBlank()) throw new IllegalArgumentException("S3_BUCKET required");
        if (create) {
            try {
                client.headBucket(b -> b.bucket(bucket));
            } catch (NoSuchBucketException missing) {
                client.createBucket(b -> b.bucket(bucket));
            }
        }
        return new S3ObjectStorage(client, bucket);
    }

    @Bean
    @ConditionalOnProperty(name = "nexamind.publisher", havingValue = "rabbit", matchIfMissing = true)
    EventPublisher publisher(JsonMapper json, @Value("${RABBITMQ_HOST}") String host,
                             @Value("${RABBITMQ_USER}") String user, @Value("${RABBITMQ_PASSWORD}") String password) {
        if (host.isBlank() || user.isBlank() || password.isBlank()) {
            throw new IllegalArgumentException("RabbitMQ host and credentials required");
        }
        var factory = new ConnectionFactory();
        factory.setHost(host);
        factory.setUsername(user);
        factory.setPassword(password);
        factory.setAutomaticRecoveryEnabled(false);
        factory.setConnectionTimeout(5000);
        factory.setHandshakeTimeout(5000);
        factory.setChannelRpcTimeout(5000);
        return new RabbitPublisher(json, factory);
    }
}
