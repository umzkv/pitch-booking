package kg.pitchbooking.common.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import kg.pitchbooking.IntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.rabbitmq.RabbitMQContainer;

@Import(OutboxPublisherIT.RabbitConfiguration.class)
class OutboxPublisherIT extends IntegrationTest {

    private static final String QUEUE = "outbox-test";

    @Autowired
    private OutboxPublisher publisher;

    @Autowired
    private OutboxRepository outboxRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private AmqpAdmin amqpAdmin;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private TopicExchange exchange;

    @AfterEach
    void deleteQueue() {
        amqpAdmin.deleteQueue(QUEUE);
    }

    @Test
    void publishesEventOnce() {
        bindQueue();
        UUID eventId = addEvent();

        publisher.publishPending();
        publisher.publishPending();

        Message message = rabbitTemplate.receive(QUEUE, 5_000);
        assertThat(message.getMessageProperties().getMessageId()).isEqualTo(eventId.toString());
        assertThat(new String(message.getBody(), StandardCharsets.UTF_8)).isEqualTo("{\"bookingId\": 1}");
        assertThat(rabbitTemplate.receive(QUEUE)).isNull();
        assertThat(countUnpublished()).isZero();
    }

    @Test
    void keepsEventUntilSomeQueueAcceptsIt() {
        addEvent();

        publisher.publishPending();
        assertThat(countUnpublished()).isEqualTo(1);

        bindQueue();
        publisher.publishPending();
        assertThat(countUnpublished()).isZero();
        assertThat(rabbitTemplate.receive(QUEUE, 5_000)).isNotNull();
    }

    private void bindQueue() {
        amqpAdmin.declareExchange(exchange);
        amqpAdmin.declareQueue(new Queue(QUEUE));
        amqpAdmin.declareBinding(BindingBuilder.bind(new Queue(QUEUE)).to(exchange).with("booking.*"));
    }

    private UUID addEvent() {
        UUID id = UUID.randomUUID();
        new TransactionTemplate(transactionManager).executeWithoutResult(status ->
                outboxRepository.add(new OutboxEvent(id, "booking.created", "{\"bookingId\": 1}"), NOW));
        return id;
    }

    private int countUnpublished() {
        return jdbc.sql("SELECT count(*) FROM outbox_events WHERE published_at IS NULL").query(Integer.class).single();
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class RabbitConfiguration {

        @Bean
        @ServiceConnection
        RabbitMQContainer rabbitContainer() {
            return new RabbitMQContainer("rabbitmq:4-management-alpine");
        }
    }
}
