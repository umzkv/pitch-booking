package kg.pitchbooking.booking;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import kg.pitchbooking.common.time.TimeRange;

public record BookingRequest(@NotNull Long pitchId, @NotNull Instant startAt, @NotNull Instant endAt) {

    @AssertTrue(message = "must be before endAt")
    boolean isStartBeforeEnd() {
        return startAt == null || endAt == null || startAt.isBefore(endAt);
    }

    TimeRange range() {
        return new TimeRange(startAt, endAt);
    }
}
