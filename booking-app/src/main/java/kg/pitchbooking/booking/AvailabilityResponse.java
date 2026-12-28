package kg.pitchbooking.booking;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

public record AvailabilityResponse(LocalDate date, ZoneId timeZone, List<Slot> slots) {

    public record Slot(Instant startAt, Instant endAt, boolean available) {
    }
}
