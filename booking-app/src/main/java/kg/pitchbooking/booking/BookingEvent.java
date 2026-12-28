package kg.pitchbooking.booking;

import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;

/** Public contract between services. Fields may be added, but not renamed or removed. */
public record BookingEvent(
        UUID eventId,
        Type type,
        Instant occurredAt,
        Long bookingId,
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
}
