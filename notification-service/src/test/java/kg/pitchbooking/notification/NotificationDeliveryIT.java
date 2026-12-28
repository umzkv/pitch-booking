package kg.pitchbooking.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;

@SpringBootTest(properties = {
        "app.telegram.bot-token=test-token",
        "spring.rabbitmq.listener.simple.retry.initial-interval=10ms",
        "spring.rabbitmq.listener.simple.retry.max-interval=20ms"
})
class NotificationDeliveryIT {

    private static final long PLAYER_CHAT = 200;
    private static final TelegramStub TELEGRAM = startTelegram();

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private AmqpAdmin amqpAdmin;

    @Autowired
    private JdbcClient jdbc;

    @DynamicPropertySource
    static void useTelegramStub(DynamicPropertyRegistry registry) {
        registry.add("app.telegram.base-url", TELEGRAM::baseUrl);
    }

    @BeforeEach
    void reset() {
        TELEGRAM.reset();
        jdbc.sql("TRUNCATE notifications").update();
        amqpAdmin.purgeQueue(NotificationConfig.DEAD_LETTER_QUEUE);
    }

    @AfterAll
    static void stopTelegram() {
        TELEGRAM.stop();
    }

    @Test
    void sendsRepeatedEventOnlyOnce() {
        UUID eventId = UUID.randomUUID();
        UUID nextEventId = UUID.randomUUID();

        publish(eventId, PLAYER_CHAT);
        publish(eventId, PLAYER_CHAT);
        publish(nextEventId, PLAYER_CHAT);

        // Messages of one queue are handled in order, so the third one proves that the second was skipped.
        await().until(() -> isRecorded(nextEventId));
        assertThat(TELEGRAM.requests()).hasSize(2);
    }

    @Test
    void retriesTemporaryFailure() {
        TELEGRAM.failNext(500, 429);
        UUID eventId = UUID.randomUUID();

        publish(eventId, PLAYER_CHAT);

        await().until(() -> isRecorded(eventId));
        assertThat(TELEGRAM.requests()).hasSize(3);
        assertThat(statusOf(eventId)).isEqualTo("SENT");
    }

    @Test
    void movesEventToDeadLetterQueueAfterLastAttempt() {
        TELEGRAM.failAlways(500);
        UUID eventId = UUID.randomUUID();

        publish(eventId, PLAYER_CHAT);

        Message dead = rabbitTemplate.receive(NotificationConfig.DEAD_LETTER_QUEUE, 10_000);
        assertThat(dead).isNotNull();
        assertThat(dead.getMessageProperties().getMessageId()).isEqualTo(eventId.toString());
        assertThat(TELEGRAM.requests()).hasSize(5);
        assertThat(isRecorded(eventId)).isFalse();
    }

    @Test
    void doesNotRetryWhenUserBlockedBot() {
        TELEGRAM.failNext(403);
        UUID eventId = UUID.randomUUID();

        publish(eventId, PLAYER_CHAT);

        await().until(() -> isRecorded(eventId));
        assertThat(statusOf(eventId)).isEqualTo("UNDELIVERABLE");
        assertThat(TELEGRAM.requests()).hasSize(1);
    }

    @Test
    void ignoresEventWhoseRecipientHasNoTelegram() {
        UUID eventId = UUID.randomUUID();

        publish(UUID.randomUUID(), null);
        publish(eventId, PLAYER_CHAT);

        await().until(() -> isRecorded(eventId));
        assertThat(TELEGRAM.requests()).hasSize(1);
    }

    /** The body has exactly the shape written by BookingEventRecorder, including fields this service ignores. */
    private void publish(UUID eventId, Long playerChatId) {
        String body = """
                {"eventId": "%s", "type": "CONFIRMED", "occurredAt": "2026-06-01T06:00:00Z", "bookingId": 1,
                 "pitchName": "Arena", "timeZone": "Asia/Bishkek", "startAt": "2026-06-02T12:00:00Z",
                 "endAt": "2026-06-02T13:00:00Z", "cancelledBy": null, "cancellationReason": null,
                 "playerChatId": %s, "ownerChatId": 100}
                """.formatted(eventId, playerChatId);
        Message message = MessageBuilder.withBody(body.getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setMessageId(eventId.toString())
                .build();
        rabbitTemplate.send(NotificationConfig.EXCHANGE, "booking.confirmed", message);
    }

    private boolean isRecorded(UUID eventId) {
        return jdbc.sql("SELECT count(*) FROM notifications WHERE event_id = ?")
                .param(eventId).query(Integer.class).single() == 1;
    }

    private String statusOf(UUID eventId) {
        return jdbc.sql("SELECT status FROM notifications WHERE event_id = ?")
                .param(eventId).query(String.class).single();
    }

    private static TelegramStub startTelegram() {
        try {
            return new TelegramStub();
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Containers {

        @Bean
        @ServiceConnection
        PostgreSQLContainer postgresContainer() {
            return new PostgreSQLContainer("postgres:17-alpine").withUrlParam("currentSchema", "notifications");
        }

        @Bean
        @ServiceConnection
        RabbitMQContainer rabbitContainer() {
            return new RabbitMQContainer("rabbitmq:4-management-alpine");
        }
    }
}
