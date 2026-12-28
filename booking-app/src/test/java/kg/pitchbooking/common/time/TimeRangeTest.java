package kg.pitchbooking.common.time;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TimeRangeTest {

    private final TimeRange tenToTwelve = range("10:00", "12:00");

    @ParameterizedTest(name = "{2}: {0}-{1}")
    @CsvSource({
            "08:00, 10:00, adjacent before, false",
            "12:00, 13:00, adjacent after,  false",
            "09:00, 10:30, overlaps start,  true",
            "11:30, 13:00, overlaps end,    true",
            "10:30, 11:30, inside,          true",
            "09:00, 13:00, encloses,        true",
            "10:00, 12:00, identical,       true"
    })
    void detectsOverlap(String start, String end, String description, boolean expected) {
        TimeRange other = range(start, end);

        assertThat(tenToTwelve.overlaps(other)).isEqualTo(expected);
        assertThat(other.overlaps(tenToTwelve)).isEqualTo(expected);
    }

    @Test
    void rejectsEmptyAndReversedRanges() {
        assertThatIllegalArgumentException().isThrownBy(() -> range("10:00", "10:00"));
        assertThatIllegalArgumentException().isThrownBy(() -> range("12:00", "10:00"));
    }

    private static TimeRange range(String start, String end) {
        return new TimeRange(
                Instant.parse("2026-06-01T" + start + ":00Z"), Instant.parse("2026-06-01T" + end + ":00Z"));
    }
}
