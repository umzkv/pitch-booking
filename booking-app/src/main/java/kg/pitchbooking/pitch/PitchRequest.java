package kg.pitchbooking.pitch;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.ZoneId;

public record PitchRequest(
        @NotBlank @Size(max = 120) String name,
        @Size(max = 2000) String description,
        @NotBlank @Size(max = 255) String address,
        @NotNull SurfaceType surfaceType,
        @NotNull @Positive @Digits(integer = 8, fraction = 2) BigDecimal pricePerHour,
        ZoneId timeZone) {

    private static final ZoneId DEFAULT_TIME_ZONE = ZoneId.of("Asia/Bishkek");

    public PitchRequest {
        if (timeZone == null) {
            timeZone = DEFAULT_TIME_ZONE;
        }
    }
}
