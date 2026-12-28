package kg.pitchbooking.pitch;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import kg.pitchbooking.common.time.TimeRange;

public class OpeningSchedule {

    private final Collection<OpeningHours> openingHours;
    private final ZoneId timeZone;

    public OpeningSchedule(Collection<OpeningHours> openingHours, ZoneId timeZone) {
        this.openingHours = openingHours;
        this.timeZone = timeZone;
    }

    /** The interval that starts on the given local date. It may end on the next one. */
    public Optional<TimeRange> openingOn(LocalDate date) {
        return openingHours.stream()
                .filter(hours -> hours.dayOfWeek() == date.getDayOfWeek())
                .map(hours -> hours.on(date, timeZone))
                .findFirst();
    }

    /**
     * Adjacent days are joined, so a pitch open around the clock accepts a range that crosses midnight.
     * The range must be shorter than a day.
     */
    public boolean covers(TimeRange range) {
        LocalDate date = LocalDate.ofInstant(range.start(), timeZone);
        List<TimeRange> openings = Stream.of(date.minusDays(1), date, date.plusDays(1))
                .flatMap(day -> openingOn(day).stream())
                .toList();

        var coveredUntil = range.start();
        for (TimeRange opening : openings) {
            if (!opening.start().isAfter(coveredUntil) && opening.end().isAfter(coveredUntil)) {
                coveredUntil = opening.end();
            }
        }
        return !coveredUntil.isBefore(range.end());
    }
}
