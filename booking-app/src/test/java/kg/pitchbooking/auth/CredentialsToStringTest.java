package kg.pitchbooking.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Spring MVC logs request and response bodies with toString() at DEBUG level. */
class CredentialsToStringTest {

    @Test
    void neverContainsSecrets() {
        List<Object> bodies = List.of(
                new RegisterRequest("a@example.com", "top-secret", "A", RegisterRequest.Role.PLAYER),
                new LoginRequest("a@example.com", "top-secret"),
                new RefreshTokenRequest("top-secret"),
                new TokenResponse("top-secret", "Bearer", 900, "top-secret"));

        assertThat(bodies).noneSatisfy(body -> assertThat(body.toString()).contains("top-secret"));
    }
}
