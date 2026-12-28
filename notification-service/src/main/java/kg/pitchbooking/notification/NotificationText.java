package kg.pitchbooking.notification;

import java.time.format.DateTimeFormatter;
import java.util.Locale;

final class NotificationText {

    private static final DateTimeFormatter START = DateTimeFormatter.ofPattern("d MMMM, HH:mm", Locale.ENGLISH);
    private static final DateTimeFormatter END = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH);

    private NotificationText() {
    }

    static String of(BookingEvent event) {
        String booking = "%s, %s-%s".formatted(
                event.pitchName(),
                START.format(event.startAt().atZone(event.timeZone())),
                END.format(event.endAt().atZone(event.timeZone())));
        return switch (event.type()) {
            case CREATED -> "New booking request: " + booking + ". Confirm it before it expires.";
            case CONFIRMED -> "Your booking is confirmed: " + booking + ".";
            case EXPIRED -> "The owner did not confirm your booking in time: " + booking + ".";
            case CANCELLED -> "Booking cancelled: " + booking + "." + reason(event);
        };
    }

    private static String reason(BookingEvent event) {
        return event.cancellationReason() == null ? "" : " Reason: " + event.cancellationReason();
    }
}
