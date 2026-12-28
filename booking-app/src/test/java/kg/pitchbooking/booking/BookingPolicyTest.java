package kg.pitchbooking.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.stream.Stream;
import kg.pitchbooking.common.time.TimeRange;
import kg.pitchbooking.pitch.OpeningHours;
import kg.pitchbooking.pitch.Pitch;
import kg.pitchbooking.pitch.PitchRequest;
import kg.pitchbooking.pitch.SurfaceType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class BookingPolicyTest {

    private static final Instant NOW = Instant.parse("2026-06-01T06:00:00Z");

    @ParameterizedTest
    @ValueSource(ints = {60, 90, 120, 150, 180})
    void acceptsAllowedDurations(int minutes) {
        assertThatCode(() -> validate(startingIn(Duration.ofHours(1), minutes))).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(ints = {30, 210})
    void rejectsTooShortAndTooLongBookings(int minutes) {
        assertRejected(startingIn(Duration.ofHours(1), minutes), "1 to 3 hours");
    }

    @Test
    void rejectsUnalignedStartAndEnd() {
        assertRejected(startingIn(Duration.ofMinutes(75), 60), "30-minute boundary");
        assertRejected(startingIn(Duration.ofSeconds(3601), 60), "30-minute boundary");
        assertRejected(startingIn(Duration.ofHours(1), 75), "30-minute boundary");
    }

    @Test
    void alignsSlotsToLocalTimeOfPitch() {
        // Kathmandu is UTC+05:45, so a local half-hour boundary is not one in UTC
        Pitch pitch = pitch(ZoneId.of("Asia/Kathmandu"), "00:00", "00:00");
        Instant localTwoPm = Instant.parse("2026-06-01T08:15:00Z");

        assertThatCode(() -> BookingPolicy.validate(
                pitch, new TimeRange(localTwoPm, localTwoPm.plus(Duration.ofHours(1))), NOW))
                .doesNotThrowAnyException();
    }

    @Test
    void rejectsBookingThatDoesNotStartInFuture() {
        assertRejected(startingIn(Duration.ZERO, 60), "in the future");
        assertRejected(startingIn(Duration.ofHours(-1), 60), "in the future");
    }

    @Test
    void acceptsExactlyThirtyDaysAheadAndNothingLater() {
        assertThatCode(() -> validate(startingIn(Duration.ofDays(30), 60))).doesNotThrowAnyException();
        assertRejected(startingIn(Duration.ofDays(30).plusMinutes(30), 60), "30 days");
    }

    @Test
    void rejectsBookingOutsideOpeningHours() {
        Pitch pitch = pitch(ZoneId.of("Asia/Bishkek"), "08:00", "14:00");

        assertThatThrownBy(() -> BookingPolicy.validate(pitch, startingIn(Duration.ofMinutes(90), 60), NOW))
                .hasMessageContaining("opening hours");
    }

    @ParameterizedTest
    @CsvSource({"2500.00, 60, 2500.00", "2500.00, 90, 3750.00", "999.99, 90, 1499.99", "0.01, 90, 0.02"})
    void calculatesTotalPrice(BigDecimal pricePerHour, int minutes, BigDecimal expected) {
        assertThat(BookingPolicy.totalPrice(pricePerHour, Duration.ofMinutes(minutes))).isEqualTo(expected);
    }

    private static void validate(TimeRange range) {
        BookingPolicy.validate(pitch(ZoneId.of("Asia/Bishkek"), "00:00", "00:00"), range, NOW);
    }

    private static void assertRejected(TimeRange range, String message) {
        assertThatThrownBy(() -> validate(range)).hasMessageContaining(message);
    }

    private static TimeRange startingIn(Duration delay, int minutes) {
        Instant start = NOW.plus(delay);
        return new TimeRange(start, start.plus(Duration.ofMinutes(minutes)));
    }

    private static Pitch pitch(ZoneId timeZone, String opensAt, String closesAt) {
        Pitch pitch = new Pitch(1L, new PitchRequest(
                "Arena", null, "Bishkek", SurfaceType.INDOOR, new BigDecimal("2500.00"), timeZone), NOW);
        pitch.replaceOpeningHours(Stream.of(DayOfWeek.values())
                .map(day -> new OpeningHours(day, LocalTime.parse(opensAt), LocalTime.parse(closesAt)))
                .toList());
        return pitch;
    }
}
