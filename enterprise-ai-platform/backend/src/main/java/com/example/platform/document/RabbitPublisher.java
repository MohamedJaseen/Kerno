package com.example.platform.document;

import com.rabbitmq.client.ConnectionFactory;
import com.rabbitmq.client.MessageProperties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;
import com.example.platform.shared.DependencyUnavailable;

@Component
@ConditionalOnProperty(name = "nexamind.pipeline.enabled", havingValue = "true")
class RabbitPublisher implements EventPublisher {
    private final ConnectionFactory factory;
    private final JsonMapper json;

    RabbitPublisher(JsonMapper json, @Value("${RABBITMQ_HOST}") String host, @Value("${RABBITMQ_USER}") String user,
                    @Value("${RABBITMQ_PASSWORD}") String password) {
        this.json = json;
        factory = new ConnectionFactory();
        factory.setHost(host);
        factory.setUsername(user);
        factory.setPassword(password);
        factory.setAutomaticRecoveryEnabled(false);
        factory.setConnectionTimeout(5000);
        factory.setHandshakeTimeout(5000);
        factory.setChannelRpcTimeout(5000);
    }

    @Override
    public void publish(Ingestion event) {
        try (var connection = factory.newConnection(); var channel = connection.createChannel()) {
            channel.queueDeclare("nexamind.ingest", true, false, false, null);
            channel.confirmSelect();
            channel.basicPublish("", "nexamind.ingest", MessageProperties.PERSISTENT_TEXT_PLAIN,
                json.writeValueAsBytes(event));
            channel.waitForConfirmsOrDie(5000);
        } catch (Exception failure) {
            if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
            throw new DependencyUnavailable(failure);
        }
    }
}
