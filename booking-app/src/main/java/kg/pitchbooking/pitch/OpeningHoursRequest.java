package kg.pitchbooking.pitch;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import java.util.List;

public record OpeningHoursRequest(@NotNull List<@NotNull @Valid OpeningHoursDto> openingHours) {

    @AssertTrue(message = "must contain at most one interval per day")
    boolean isEveryDayUnique() {
        return openingHours == null
                || openingHours.contains(null)
                || openingHours.stream().map(OpeningHoursDto::dayOfWeek).distinct().count() == openingHours.size();
    }
}
