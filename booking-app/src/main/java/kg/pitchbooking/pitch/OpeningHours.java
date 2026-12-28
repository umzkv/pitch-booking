package kg.pitchbooking.pitch;

import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import kg.pitchbooking.common.time.TimeRange;

@Embeddable
public record OpeningHours(
        @Enumerated(EnumType.STRING) DayOfWeek dayOfWeek,
        LocalTime opensAt,
        LocalTime closesAt) {

    TimeRange on(LocalDate date, ZoneId timeZone) {
        boolean closesNextDay = !closesAt.isAfter(opensAt);
        LocalDate closingDate = closesNextDay ? date.plusDays(1) : date;
        return new TimeRange(
                date.atTime(opensAt).atZone(timeZone).toInstant(),
                closingDate.atTime(closesAt).atZone(timeZone).toInstant());
    }
}
