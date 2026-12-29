package com.nexamind.ingestion.infrastructure;

import com.nexamind.ingestion.application.port.out.EventPublisher;
import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.ConnectionFactory;
import com.rabbitmq.client.MessageProperties;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import static org.mockito.Mockito.*;
import tools.jackson.databind.json.JsonMapper;

class RabbitPublisherTest implements EventPublisherContract {
    private final Channel channel = mock(Channel.class);
    private final ConnectionFactory factory = mock(ConnectionFactory.class);
    private final JsonMapper mapper = JsonMapper.builder().build();

    @BeforeEach
    void connect() throws Exception {
        var connection = mock(Connection.class);
        when(factory.newConnection()).thenReturn(connection);
        when(connection.createChannel()).thenReturn(channel);
    }

    @Override
    public EventPublisher publisher() {
        return new RabbitPublisher(mapper, factory);
    }

    @Override
    public void simulateConfirmationTimeout() throws Exception {
        doThrow(new TimeoutException()).when(channel).waitForConfirmsOrDie(5000);
    }

    @Override
    public void verifyConfirmed(EventPublisher.Ingestion event) throws Exception {
        var calls = inOrder(channel);
        calls.verify(channel).queueDeclare("nexamind.ingest", true, false, false, null);
        calls.verify(channel).confirmSelect();
        calls.verify(channel).basicPublish("", "nexamind.ingest", MessageProperties.PERSISTENT_TEXT_PLAIN,
            mapper.writeValueAsBytes(event));
        calls.verify(channel).waitForConfirmsOrDie(5000);
    }
}
