package kg.pitchbooking.booking;

/** {@code replayed} is true when the idempotency key matched a booking created earlier. */
public record BookingCreation(BookingResponse booking, boolean replayed) {
}
