package kg.pitchbooking.booking;

public enum BookingStatus {
    PENDING,
    CONFIRMED,
    CANCELLED,
    EXPIRED;

    boolean canChangeTo(BookingStatus target) {
        return switch (this) {
            case PENDING -> target != PENDING;
            case CONFIRMED -> target == CANCELLED;
            case CANCELLED, EXPIRED -> false;
        };
    }
}
