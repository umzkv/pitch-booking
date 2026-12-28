package kg.pitchbooking.booking;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import kg.pitchbooking.common.error.ApiException;
import kg.pitchbooking.common.error.ErrorCode;
import kg.pitchbooking.common.time.TimeRange;
import kg.pitchbooking.pitch.Pitch;

/** Rules a new booking has to satisfy regardless of other bookings. */
final class BookingPolicy {

    static final Duration SLOT = Duration.ofMinutes(30);
    static final Duration MIN_DURATION = Duration.ofHours(1);
    static final Duration MAX_DURATION = Duration.ofHours(3);
    static final Duration MAX_ADVANCE = Duration.ofDays(30);

    private static final BigDecimal MINUTES_PER_HOUR = BigDecimal.valueOf(60);

    private BookingPolicy() {
    }

    static void validate(Pitch pitch, TimeRange range, Instant now) {
        if (!isSlotAligned(range.start(), pitch.getTimeZone()) || !isSlotAligned(range.end(), pitch.getTimeZone())) {
            throw invalid("Booking must start and end on a 30-minute boundary.");
        }
        if (range.duration().compareTo(MIN_DURATION) < 0 || range.duration().compareTo(MAX_DURATION) > 0) {
            throw invalid("Booking must last from 1 to 3 hours.");
        }
        if (!range.start().isAfter(now)) {
            throw invalid("Booking must start in the future.");
        }
        if (range.start().isAfter(now.plus(MAX_ADVANCE))) {
            throw invalid("Booking can be made at most 30 days in advance.");
        }
        if (!pitch.schedule().covers(range)) {
            throw invalid("Booking must fit into the opening hours of the pitch.");
        }
    }

    static BigDecimal totalPrice(BigDecimal pricePerHour, Duration duration) {
        return pricePerHour
                .multiply(BigDecimal.valueOf(duration.toMinutes()))
                .divide(MINUTES_PER_HOUR, 2, RoundingMode.HALF_UP);
    }

    private static boolean isSlotAligned(Instant instant, ZoneId timeZone) {
        return LocalTime.ofInstant(instant, timeZone).toNanoOfDay() % SLOT.toNanos() == 0;
    }

    private static ApiException invalid(String message) {
        return new ApiException(ErrorCode.VALIDATION_FAILED, message);
    }
}
