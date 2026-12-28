package kg.pitchbooking.booking;

import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import kg.pitchbooking.common.outbox.OutboxEvent;
import kg.pitchbooking.common.outbox.OutboxRepository;
import kg.pitchbooking.pitch.Pitch;
import kg.pitchbooking.user.User;
import kg.pitchbooking.user.UserRepository;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
public class BookingEventRecorder {

    private final OutboxRepository outboxRepository;
    private final UserRepository userRepository;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    public BookingEventRecorder(
            OutboxRepository outboxRepository, UserRepository userRepository, JsonMapper jsonMapper, Clock clock) {
        this.outboxRepository = outboxRepository;
        this.userRepository = userRepository;
        this.jsonMapper = jsonMapper;
        this.clock = clock;
    }

    /** Must be called inside the transaction that changes the booking. */
    public void record(BookingEvent.Type type, Booking booking) {
        Pitch pitch = booking.getPitch();
        User owner = userRepository.findById(pitch.getOwnerId()).orElseThrow();
        Instant now = clock.instant();
        BookingEvent event = new BookingEvent(
                UUID.randomUUID(),
                type,
                now,
                booking.getId(),
                pitch.getName(),
                pitch.getTimeZone(),
                booking.getStartAt(),
                booking.getEndAt(),
                booking.getCancelledBy(),
                booking.getCancellationReason(),
                booking.getPlayer().getTelegramChatId(),
                owner.getTelegramChatId());
        String routingKey = "booking." + type.name().toLowerCase(Locale.ROOT);
        outboxRepository.add(new OutboxEvent(event.eventId(), routingKey, jsonMapper.writeValueAsString(event)), now);
    }
}
