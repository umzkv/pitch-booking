package kg.pitchbooking.booking;

import static kg.pitchbooking.booking.BookingStatus.CANCELLED;
import static kg.pitchbooking.booking.BookingStatus.CONFIRMED;
import static kg.pitchbooking.booking.BookingStatus.EXPIRED;
import static kg.pitchbooking.booking.BookingStatus.PENDING;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import kg.pitchbooking.common.error.ApiException;
import kg.pitchbooking.common.error.ErrorCode;
import kg.pitchbooking.common.time.TimeRange;
import kg.pitchbooking.pitch.Pitch;
import kg.pitchbooking.pitch.PitchRequest;
import kg.pitchbooking.pitch.SurfaceType;
import kg.pitchbooking.user.User;
import kg.pitchbooking.user.UserRole;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class BookingTest {

    private static final Instant NOW = Instant.parse("2026-06-01T06:00:00Z");
    private static final Instant START = NOW.plus(Duration.ofHours(10));
    private static final Instant DEADLINE = NOW.plus(Duration.ofMinutes(15));

    @ParameterizedTest
    @EnumSource(BookingStatus.class)
    void allowsOnlyDocumentedTransitions(BookingStatus from) {
        Map<BookingStatus, Set<BookingStatus>> allowed = Map.of(
                PENDING, Set.of(CONFIRMED, CANCELLED, EXPIRED),
                CONFIRMED, Set.of(CANCELLED),
                CANCELLED, Set.of(),
                EXPIRED, Set.of());

        for (BookingStatus to : BookingStatus.values()) {
            assertThat(from.canChangeTo(to)).as("%s -> %s", from, to).isEqualTo(allowed.get(from).contains(to));
        }
    }

    @Test
    void canBeConfirmedUntilDeadline() {
        Booking booking = bookingStartingAt(START);

        booking.confirm(DEADLINE.minusNanos(1));

        assertThat(booking.getStatus()).isEqualTo(CONFIRMED);
    }

    @Test
    void cannotBeConfirmedAtDeadlineEvenIfJobHasNotRun() {
        Booking booking = bookingStartingAt(START);

        assertFailsWith(ErrorCode.INVALID_BOOKING_STATE, () -> booking.confirm(DEADLINE));
        assertThat(booking.getStatus()).isEqualTo(PENDING);
    }

    @Test
    void expiresAtDeadlineButNotEarlier() {
        Booking booking = bookingStartingAt(START);

        assertThatIllegalStateException().isThrownBy(() -> booking.expire(DEADLINE.minusNanos(1)));
        booking.expire(DEADLINE);

        assertThat(booking.getStatus()).isEqualTo(EXPIRED);
    }

    @Test
    void pendingBookingNeverOutlivesItsStart() {
        Instant soon = NOW.plus(Duration.ofMinutes(5));

        assertThat(bookingStartingAt(soon).getExpiresAt()).isEqualTo(soon);
    }

    @Test
    void playerCancelsSixHoursBeforeStartButNotLater() {
        Instant limit = START.minus(Duration.ofHours(6));
        Booking inTime = bookingStartingAt(START);
        Booking late = bookingStartingAt(START);

        inTime.cancelByPlayer(null, limit);

        assertThat(inTime.getStatus()).isEqualTo(CANCELLED);
        assertThat(inTime.getCancelledBy()).isEqualTo(CancelledBy.PLAYER);
        assertFailsWith(ErrorCode.CANCELLATION_TOO_LATE, () -> late.cancelByPlayer(null, limit.plusNanos(1)));
        assertThat(late.getStatus()).isEqualTo(PENDING);
    }

    @Test
    void ownerCancelsConfirmedBookingUntilStart() {
        Booking booking = bookingStartingAt(START);
        booking.confirm(NOW);

        assertFailsWith(ErrorCode.CANCELLATION_TOO_LATE, () -> booking.cancelByOwner("Flooded", START));
        booking.cancelByOwner("Flooded", START.minusNanos(1));

        assertThat(booking.getStatus()).isEqualTo(CANCELLED);
        assertThat(booking.getCancelledBy()).isEqualTo(CancelledBy.OWNER);
        assertThat(booking.getCancellationReason()).isEqualTo("Flooded");
    }

    @Test
    void ownerMustExplainCancellation() {
        assertFailsWith(ErrorCode.VALIDATION_FAILED, () -> bookingStartingAt(START).cancelByOwner(" ", NOW));
    }

    @Test
    void finalStatusesCannotChange() {
        Booking cancelled = bookingStartingAt(START);
        cancelled.cancelByPlayer(null, NOW);
        Booking expired = bookingStartingAt(START);
        expired.expire(DEADLINE);

        assertFailsWith(ErrorCode.INVALID_BOOKING_STATE, () -> cancelled.confirm(NOW));
        assertFailsWith(ErrorCode.INVALID_BOOKING_STATE, () -> cancelled.cancelByOwner("Again", NOW));
        assertFailsWith(ErrorCode.INVALID_BOOKING_STATE, () -> expired.confirm(NOW));
        assertFailsWith(ErrorCode.INVALID_BOOKING_STATE, () -> expired.cancelByPlayer(null, NOW));
    }

    private static void assertFailsWith(ErrorCode code, Runnable action) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(ApiException.class, ex -> assertThat(ex.code()).isEqualTo(code));
    }

    private static Booking bookingStartingAt(Instant start) {
        Pitch pitch = new Pitch(1L, new PitchRequest(
                "Arena", null, "Bishkek", SurfaceType.INDOOR, new BigDecimal("2500.00"), null), NOW);
        User player = new User("player@example.com", "hash", "Player", UserRole.PLAYER, NOW);
        return new Booking(pitch, player, new TimeRange(start, start.plus(Duration.ofHours(1))), null, NOW);
    }
}
