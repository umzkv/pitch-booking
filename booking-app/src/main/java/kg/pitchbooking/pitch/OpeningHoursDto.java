package kg.pitchbooking.pitch;

import jakarta.validation.constraints.NotNull;
import java.time.DayOfWeek;
import java.time.LocalTime;

public record OpeningHoursDto(
        @NotNull DayOfWeek dayOfWeek,
        @NotNull @HalfHourAligned LocalTime opensAt,
        @NotNull @HalfHourAligned LocalTime closesAt) {

    static OpeningHoursDto from(OpeningHours hours) {
        return new OpeningHoursDto(hours.dayOfWeek(), hours.opensAt(), hours.closesAt());
    }

    OpeningHours toOpeningHours() {
        return new OpeningHours(dayOfWeek, opensAt, closesAt);
    }
}
