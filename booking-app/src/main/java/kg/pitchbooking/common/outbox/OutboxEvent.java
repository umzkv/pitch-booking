package kg.pitchbooking.common.outbox;

import java.util.UUID;

public record OutboxEvent(UUID id, String routingKey, String payload) {
}
