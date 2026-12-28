package kg.pitchbooking.pitch;

import static java.time.DayOfWeek.MONDAY;
import static java.time.DayOfWeek.TUESDAY;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import kg.pitchbooking.common.time.TimeRange;
import org.junit.jupiter.api.Test;

class OpeningScheduleTest {

    private static final ZoneId BISHKEK = ZoneId.of("Asia/Bishkek");
    private static final String MON = "2026-06-01T";
    private static final String TUE = "2026-06-02T";
    private static final String WED = "2026-06-03T";

    @Test
    void acceptsRangeUpToBothEdgesOfTheDay() {
        OpeningSchedule schedule = schedule(hours(MONDAY, "08:00", "22:00"));

        assertThat(schedule.covers(range(MON + "08:00", MON + "09:00"))).isTrue();
        assertThat(schedule.covers(range(MON + "21:00", MON + "22:00"))).isTrue();
        assertThat(schedule.covers(range(MON + "07:30", MON + "08:30"))).isFalse();
        assertThat(schedule.covers(range(MON + "21:30", MON + "22:30"))).isFalse();
    }

    @Test
    void acceptsRangeThatCrossesMidnightInsideOneOpening() {
        OpeningSchedule schedule = schedule(hours(MONDAY, "18:00", "02:00"));

        assertThat(schedule.covers(range(MON + "23:00", TUE + "01:00"))).isTrue();
        assertThat(schedule.covers(range(TUE + "00:30", TUE + "02:00"))).isTrue();
        assertThat(schedule.covers(range(TUE + "01:30", TUE + "02:30"))).isFalse();
        assertThat(schedule.covers(range(MON + "00:30", MON + "01:30"))).isFalse();
    }

    @Test
    void joinsAdjacentDaysOfPitchOpenAroundTheClock() {
        OpeningSchedule schedule = schedule(hours(MONDAY, "00:00", "00:00"), hours(TUESDAY, "00:00", "00:00"));

        assertThat(schedule.covers(range(MON + "23:00", TUE + "01:00"))).isTrue();
        assertThat(schedule.covers(range(TUE + "23:00", WED + "01:00"))).isFalse();
    }

    @Test
    void doesNotJoinDaysSeparatedByGap() {
        OpeningSchedule schedule = schedule(hours(MONDAY, "18:00", "00:00"), hours(TUESDAY, "00:30", "10:00"));

        assertThat(schedule.covers(range(MON + "23:30", TUE + "01:00"))).isFalse();
    }

    @Test
    void isClosedOnDayWithoutHours() {
        OpeningSchedule schedule = schedule(hours(MONDAY, "08:00", "22:00"));

        assertThat(schedule.openingOn(LocalDate.parse("2026-06-02"))).isEmpty();
        assertThat(schedule.covers(range(TUE + "10:00", TUE + "11:00"))).isFalse();
    }

    @Test
    void interpretsHoursInPitchTimeZone() {
        OpeningHours mondayMorning = hours(MONDAY, "08:00", "10:00");
        TimeRange bishkekMorning = range(MON + "08:00", MON + "10:00");

        assertThat(new OpeningSchedule(List.of(mondayMorning), BISHKEK).covers(bishkekMorning)).isTrue();
        assertThat(new OpeningSchedule(List.of(mondayMorning), ZoneId.of("UTC")).covers(bishkekMorning)).isFalse();
    }

    private static OpeningSchedule schedule(OpeningHours... hours) {
        return new OpeningSchedule(List.of(hours), BISHKEK);
    }

    private static OpeningHours hours(DayOfWeek day, String opensAt, String closesAt) {
        return new OpeningHours(day, LocalTime.parse(opensAt), LocalTime.parse(closesAt));
    }

    private static TimeRange range(String localStart, String localEnd) {
        return new TimeRange(
                LocalDateTime.parse(localStart).atZone(BISHKEK).toInstant(),
                LocalDateTime.parse(localEnd).atZone(BISHKEK).toInstant());
    }
}
