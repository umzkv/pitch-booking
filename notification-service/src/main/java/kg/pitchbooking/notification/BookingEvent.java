package kg.pitchbooking.notification;

import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;

/**
 * This service's view of the event published by the booking application. The class is not shared on purpose:
 * a common library would force both services to be released together.
 */
public record BookingEvent(
        UUID eventId,
        Type type,
        String pitchName,
        ZoneId timeZone,
        Instant startAt,
        Instant endAt,
        CancelledBy cancelledBy,
        String cancellationReason,
        Long playerChatId,
        Long ownerChatId) {

    public enum Type {
        CREATED,
        CONFIRMED,
        CANCELLED,
        EXPIRED
    }

    public enum CancelledBy {
        PLAYER,
        OWNER
    }

    /** The side that did not cause the event, or null if it has not linked Telegram. */
    Long recipientChatId() {
        return switch (type) {
            case CREATED -> ownerChatId;
            case CONFIRMED, EXPIRED -> playerChatId;
            case CANCELLED -> cancelledBy == CancelledBy.OWNER ? playerChatId : ownerChatId;
        };
    }
}
