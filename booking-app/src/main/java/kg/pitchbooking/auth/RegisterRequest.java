package kg.pitchbooking.auth;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import kg.pitchbooking.user.UserRole;

public record RegisterRequest(
        @NotBlank @Email @Size(max = 254) String email,
        @NotBlank @Size(min = 8, max = 72) String password,
        @NotBlank @Size(max = 100) String fullName,
        @NotNull Role role) {

    /** Has no ADMIN on purpose: such a request fails before it reaches any business code. */
    public enum Role {
        PLAYER(UserRole.PLAYER),
        OWNER(UserRole.OWNER);

        private final UserRole userRole;

        Role(UserRole userRole) {
            this.userRole = userRole;
        }

        UserRole toUserRole() {
            return userRole;
        }
    }

    public RegisterRequest {
        email = email == null ? null : email.strip().toLowerCase(Locale.ROOT);
    }

    @AssertTrue(message = "must not be longer than 72 bytes, which is the BCrypt limit")
    boolean isPasswordSupportedByBcrypt() {
        return password == null || password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    @Override
    public String toString() {
        return "RegisterRequest[role=%s]".formatted(role);
    }
}
