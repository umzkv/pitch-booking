package kg.pitchbooking.notification;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;
import kg.pitchbooking.notification.BookingEvent.CancelledBy;
import kg.pitchbooking.notification.BookingEvent.Type;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class BookingEventTest {

    private static final long PLAYER = 1;
    private static final long OWNER = 2;

    @ParameterizedTest
    @CsvSource(nullValues = "-", delimiter = '|', value = {
            "CREATED   | -      | 2 | New booking request: Arena, 2 June, 23:00-01:00. Confirm it before it expires.",
            "CONFIRMED | -      | 1 | Your booking is confirmed: Arena, 2 June, 23:00-01:00.",
            "EXPIRED   | -      | 1 | The owner did not confirm your booking in time: Arena, 2 June, 23:00-01:00.",
            "CANCELLED | OWNER  | 1 | Booking cancelled: Arena, 2 June, 23:00-01:00. Reason: Flooded",
            "CANCELLED | PLAYER | 2 | Booking cancelled: Arena, 2 June, 23:00-01:00. Reason: Flooded"
    })
    void notifiesTheOtherSideInPitchTimeZone(Type type, CancelledBy cancelledBy, long recipient, String text) {
        BookingEvent event = new BookingEvent(
                UUID.randomUUID(), type, "Arena", ZoneId.of("Asia/Bishkek"),
                Instant.parse("2026-06-02T17:00:00Z"), Instant.parse("2026-06-02T19:00:00Z"),
                cancelledBy, type == Type.CANCELLED ? "Flooded" : null, PLAYER, OWNER);

        assertThat(event.recipientChatId()).isEqualTo(recipient);
        assertThat(NotificationText.of(event)).isEqualTo(text);
    }
}
