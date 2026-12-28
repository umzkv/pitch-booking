package kg.pitchbooking.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import kg.pitchbooking.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

class AuthApiIT extends IntegrationTest {

    private static final String PASSWORD = "correct-horse";

    @Autowired
    private RefreshTokenService refreshTokenService;

    @Test
    void registersUserWithoutExposingPassword() {
        MvcTestResult result = register("Player@Example.com", "PLAYER");

        assertThat(result).hasStatus(201).bodyText().doesNotContain(PASSWORD).doesNotContain("asswordHash");
        assertThat(result).bodyJson().extractingPath("$.email").isEqualTo("player@example.com");
        assertThat(jdbc.sql("SELECT password_hash FROM users").query(String.class).single()).startsWith("$2a$");
    }

    @Test
    void publicRegistrationCannotCreateAdministrator() {
        assertThat(register("admin@example.com", "ADMIN")).hasStatus(400);
        assertThat(jdbc.sql("SELECT count(*) FROM users").query(Integer.class).single()).isZero();
    }

    @Test
    void rejectsDuplicateEmailIgnoringCase() {
        register("player@example.com", "PLAYER");

        assertProblem(register("PLAYER@example.com", "OWNER"), 409, "EMAIL_ALREADY_USED");
    }

    @Test
    void rejectsPasswordLongerThanBcryptCanHash() {
        String sixtyCyrillicLetters = "п".repeat(60);

        assertProblem(send("/register", """
                {"email": "a@example.com", "password": "%s", "fullName": "A", "role": "PLAYER"}
                """.formatted(sixtyCyrillicLetters)), 400, "VALIDATION_FAILED");
    }

    @Test
    void loginReturnsWorkingAccessToken() {
        register("player@example.com", "PLAYER");

        String accessToken = read(login(PASSWORD), "$.accessToken");

        assertThat(getMe(accessToken)).hasStatusOk().bodyJson().extractingPath("$.role").isEqualTo("PLAYER");
    }

    @Test
    void loginFailsIdenticallyForWrongPasswordUnknownEmailAndBlockedUser() {
        MvcTestResult unknownEmail = login(PASSWORD);
        register("player@example.com", "PLAYER");
        MvcTestResult wrongPassword = login("wrong-password");
        jdbc.sql("UPDATE users SET blocked = TRUE").update();
        MvcTestResult blocked = login(PASSWORD);

        for (MvcTestResult result : List.of(unknownEmail, wrongPassword, blocked)) {
            assertProblem(result, 401, "INVALID_CREDENTIALS");
        }
    }

    @Test
    void accessTokenExpiresAfterFifteenMinutes() {
        register("player@example.com", "PLAYER");
        String accessToken = read(login(PASSWORD), "$.accessToken");

        clock.advance(Duration.ofMinutes(15).minusSeconds(1));
        assertThat(getMe(accessToken)).hasStatusOk();
        clock.advance(Duration.ofSeconds(2));
        assertProblem(getMe(accessToken), 401, "UNAUTHENTICATED");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "not-a-token",
            // {"alg":"none"} . {"sub":"1","role":"ADMIN","iss":"pitch-booking"} without a signature
            "eyJhbGciOiJub25lIn0.eyJzdWIiOiIxIiwicm9sZSI6IkFETUlOIiwiaXNzIjoicGl0Y2gtYm9va2luZyJ9."
    })
    void rejectsForgedTokens(String token) {
        assertProblem(getMe(token), 401, "UNAUTHENTICATED");
    }

    @Test
    void refreshTokenIsStoredOnlyAsHash() {
        register("player@example.com", "PLAYER");
        String refreshToken = read(login(PASSWORD), "$.refreshToken");

        assertThat(jdbc.sql("SELECT token_hash FROM refresh_tokens").query(String.class).single())
                .hasSize(64).isNotEqualTo(refreshToken);
    }

    @Test
    void refreshRotatesToken() {
        register("player@example.com", "PLAYER");
        String first = read(login(PASSWORD), "$.refreshToken");

        MvcTestResult refreshed = refresh(first);

        assertThat(refreshed).hasStatusOk();
        assertThat(read(refreshed, "$.refreshToken")).isNotEqualTo(first);
        assertThat(getMe(read(refreshed, "$.accessToken"))).hasStatusOk();
    }

    @Test
    void reusedRefreshTokenRevokesWholeFamilyButNotOtherLogins() {
        register("player@example.com", "PLAYER");
        String otherDevice = read(login(PASSWORD), "$.refreshToken");
        String stolen = read(login(PASSWORD), "$.refreshToken");
        String current = read(refresh(stolen), "$.refreshToken");

        assertProblem(refresh(stolen), 401, "INVALID_REFRESH_TOKEN");

        assertProblem(refresh(current), 401, "INVALID_REFRESH_TOKEN");
        assertThat(refresh(otherDevice)).hasStatusOk();
    }

    @Test
    void parallelRefreshSucceedsOnlyOnce() throws Exception {
        register("player@example.com", "PLAYER");
        String token = read(login(PASSWORD), "$.refreshToken");
        CyclicBarrier barrier = new CyclicBarrier(2);

        List<Future<Integer>> statuses;
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            statuses = Stream.of(token, token)
                    .map(value -> executor.submit(() -> {
                        barrier.await(10, TimeUnit.SECONDS);
                        return refresh(value).getResponse().getStatus();
                    }))
                    .toList();
        }

        assertThat(List.of(statuses.get(0).get(), statuses.get(1).get())).containsExactlyInAnyOrder(200, 401);
    }

    @Test
    void refreshTokenExpires() {
        register("player@example.com", "PLAYER");
        String token = read(login(PASSWORD), "$.refreshToken");
        clock.advance(Duration.ofDays(30));

        assertProblem(refresh(token), 401, "INVALID_REFRESH_TOKEN");
        refreshTokenService.deleteExpired();
        assertThat(jdbc.sql("SELECT count(*) FROM refresh_tokens").query(Integer.class).single()).isZero();
    }

    @Test
    void blockedUserCannotRefresh() {
        register("player@example.com", "PLAYER");
        String token = read(login(PASSWORD), "$.refreshToken");
        jdbc.sql("UPDATE users SET blocked = TRUE").update();

        assertProblem(refresh(token), 401, "INVALID_REFRESH_TOKEN");
    }

    @Test
    void logoutInvalidatesRefreshTokenAndCanBeRepeated() {
        register("player@example.com", "PLAYER");
        String token = read(login(PASSWORD), "$.refreshToken");

        assertThat(send("/logout", refreshBody(token))).hasStatus(204);
        assertThat(send("/logout", refreshBody(token))).hasStatus(204);

        assertProblem(refresh(token), 401, "INVALID_REFRESH_TOKEN");
    }

    private MvcTestResult register(String email, String role) {
        return send("/register", """
                {"email": "%s", "password": "%s", "fullName": "Test User", "role": "%s"}
                """.formatted(email, PASSWORD, role));
    }

    private MvcTestResult login(String password) {
        return send("/login", """
                {"email": "player@example.com", "password": "%s"}
                """.formatted(password));
    }

    private MvcTestResult refresh(String token) {
        return send("/refresh", refreshBody(token));
    }

    private static String refreshBody(String token) {
        return "{\"refreshToken\": \"%s\"}".formatted(token);
    }

    private MvcTestResult send(String path, String body) {
        return mvc.post().uri("/api/v1/auth" + path)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .exchange();
    }

    private MvcTestResult getMe(String accessToken) {
        return mvc.get().uri("/api/v1/users/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                .exchange();
    }

    private static String read(MvcTestResult result, String path) {
        return JsonPath.read(new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8), path);
    }
}
