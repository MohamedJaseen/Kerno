package com.example.platform.document;

import com.rabbitmq.client.ConnectionFactory;
import com.rabbitmq.client.MessageProperties;
import tools.jackson.databind.json.JsonMapper;
import com.example.platform.shared.DependencyUnavailable;

class RabbitPublisher implements EventPublisher {
    private final ConnectionFactory factory;
    private final JsonMapper json;

    RabbitPublisher(JsonMapper json, ConnectionFactory factory) {
        this.json = json;
        this.factory = factory;
    }

    @Override
    public void publish(Ingestion event) {
        if (Thread.currentThread().isInterrupted()) throw new DependencyUnavailable(new InterruptedException());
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
