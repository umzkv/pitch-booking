package kg.pitchbooking.pitch;

import java.math.BigDecimal;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;

public record PitchResponse(
        Long id,
        String name,
        String description,
        String address,
        SurfaceType surfaceType,
        BigDecimal pricePerHour,
        ZoneId timeZone,
        PitchStatus status,
        String rejectionReason,
        List<OpeningHoursDto> openingHours) {

    static PitchResponse from(Pitch pitch) {
        return new PitchResponse(
                pitch.getId(),
                pitch.getName(),
                pitch.getDescription(),
                pitch.getAddress(),
                pitch.getSurfaceType(),
                pitch.getPricePerHour(),
                pitch.getTimeZone(),
                pitch.getStatus(),
                pitch.getRejectionReason(),
                pitch.getOpeningHours().stream()
                        .map(OpeningHoursDto::from)
                        .sorted(Comparator.comparing(OpeningHoursDto::dayOfWeek))
                        .toList());
    }
}
