package kg.pitchbooking.pitch;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RejectPitchRequest(@NotBlank @Size(max = 500) String reason) {
}
