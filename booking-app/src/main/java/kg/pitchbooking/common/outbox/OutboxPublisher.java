package kg.pitchbooking.common.outbox;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Delivers events at least once: if the application stops after the broker has accepted an event but before
 * the commit, the event is sent again. Consumers recognize the repetition by the message id.
 */
@Component
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);
    private static final int BATCH_SIZE = 100;
    private static final long CONFIRM_TIMEOUT_SECONDS = 5;
    private static final Duration RETENTION = Duration.ofDays(7);

    private final OutboxRepository outboxRepository;
    private final RabbitTemplate rabbitTemplate;
    private final Clock clock;

    public OutboxPublisher(OutboxRepository outboxRepository, RabbitTemplate rabbitTemplate, Clock clock) {
        this.outboxRepository = outboxRepository;
        this.rabbitTemplate = rabbitTemplate;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${app.outbox.publish-interval}")
    @Transactional
    public void publishPending() {
        List<OutboxEvent> events = outboxRepository.lockUnpublished(BATCH_SIZE);
        if (events.isEmpty()) {
            return;
        }
        List<UUID> confirmed = awaitConfirmations(send(events));
        if (!confirmed.isEmpty()) {
            outboxRepository.markPublished(confirmed, clock.instant());
        }
        if (confirmed.size() < events.size()) {
            log.warn("{} of {} outbox events were not accepted by RabbitMQ and will be retried",
                    events.size() - confirmed.size(), events.size());
        }
    }

    @Scheduled(cron = "${app.outbox.cleanup-cron}", zone = "UTC")
    @Transactional
    public void deleteOldEvents() {
        log.info("Deleted {} published outbox events",
                outboxRepository.deletePublishedBefore(clock.instant().minus(RETENTION)));
    }

    private Map<UUID, CorrelationData> send(List<OutboxEvent> events) {
        Map<UUID, CorrelationData> sent = new LinkedHashMap<>();
        try {
            for (OutboxEvent event : events) {
                CorrelationData correlation = new CorrelationData(event.id().toString());
                rabbitTemplate.send(OutboxConfig.EXCHANGE, event.routingKey(), toMessage(event), correlation);
                sent.put(event.id(), correlation);
            }
        } catch (AmqpException ex) {
            log.warn("RabbitMQ is unavailable: {}", ex.getMessage());
        }
        return sent;
    }

    private static List<UUID> awaitConfirmations(Map<UUID, CorrelationData> sent) {
        List<UUID> confirmed = new ArrayList<>();
        for (Map.Entry<UUID, CorrelationData> entry : sent.entrySet()) {
            if (isAccepted(entry.getValue())) {
                confirmed.add(entry.getKey());
            }
        }
        return confirmed;
    }

    /** The broker also confirms a message that no queue wanted, but returns it first. */
    private static boolean isAccepted(CorrelationData correlation) {
        try {
            return correlation.getFuture().get(CONFIRM_TIMEOUT_SECONDS, TimeUnit.SECONDS).ack()
                    && correlation.getReturned() == null;
        } catch (ExecutionException | TimeoutException ex) {
            return false;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static Message toMessage(OutboxEvent event) {
        return MessageBuilder.withBody(event.payload().getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setMessageId(event.id().toString())
                .build();
    }
}
