package kg.pitchbooking;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Bookings of other users are covered by BookingApiIT. */
class AccessControlIT extends IntegrationTest {

    private static final String PITCH = """
            {"name": "Renamed", "address": "Bishkek", "surfaceType": "INDOOR", "pricePerHour": 1}
            """;
    private static final String NO_HOURS = "{\"openingHours\": []}";
    private static final String BOOKING = """
            {"pitchId": 1, "startAt": "2026-06-02T12:00:00Z", "endAt": "2026-06-02T13:00:00Z"}
            """;

    private Long ownerId;
    private Long otherOwnerId;
    private Long playerId;
    private Long adminId;
    private Long pitchId;

    @BeforeEach
    void createUsers() {
        ownerId = createUser("owner@example.com", "OWNER");
        otherOwnerId = createUser("other@example.com", "OWNER");
        playerId = createUser("player@example.com", "PLAYER");
        adminId = createUser("admin@example.com", "ADMIN");
        pitchId = createApprovedPitch(ownerId, "Arena", "2000");
    }

    @ParameterizedTest
    @CsvSource({
            "POST, /api/v1/pitches", "PUT, /api/v1/pitches/1", "PUT, /api/v1/pitches/1/opening-hours",
            "GET, /api/v1/pitches/my", "GET, /api/v1/pitches/1/bookings",
            "POST, /api/v1/bookings", "GET, /api/v1/bookings/my", "GET, /api/v1/bookings/1",
            "POST, /api/v1/bookings/1/confirm", "POST, /api/v1/bookings/1/cancel",
            "GET, /api/v1/users/me", "GET, /api/v1/admin/users", "GET, /api/v1/admin/pitches",
            "GET, /actuator/env", "GET, /api/v1/unknown"
    })
    void requiresAuthentication(String method, String uri) {
        MvcTestResult result = mvc.method(HttpMethod.valueOf(method)).uri(uri).exchange();

        assertProblem(result, 401, "UNAUTHENTICATED");
        assertThat(result).headers().hasHeaderSatisfying("WWW-Authenticate",
                values -> assertThat(values).first().asString().startsWith("Bearer"));
    }

    @ParameterizedTest
    @CsvSource({"/api/v1/pitches", "/api/v1/pitches/1", "/api/v1/pitches/1/availability?date=2026-06-02", "/actuator/health",
            "/v3/api-docs", "/swagger-ui/index.html"})
    void allowsAnonymousReading(String uri) {
        assertThat(mvc.get().uri(uri)).hasStatusOk();
    }

    @Test
    void playerCannotUseOwnerAndAdminEndpoints() {
        assertDenied(post("/api/v1/pitches", playerId, PITCH));
        assertDenied(put("/api/v1/pitches/" + pitchId, playerId, PITCH));
        assertDenied(post("/api/v1/bookings/1/confirm", playerId, ""));
        assertDenied(get("/api/v1/admin/users", playerId));
        assertDenied(post("/api/v1/admin/pitches/" + pitchId + "/reject", playerId, "{\"reason\": \"x\"}"));
    }

    @Test
    void ownerCannotBookOrModerate() {
        assertDenied(post("/api/v1/bookings", ownerId, BOOKING));
        assertDenied(post("/api/v1/admin/pitches/" + pitchId + "/approve", ownerId, ""));
        assertDenied(post("/api/v1/admin/users/" + playerId + "/block", ownerId, ""));
    }

    @Test
    void ownerCannotChangePitchOfAnotherOwner() {
        assertDenied(put("/api/v1/pitches/" + pitchId, otherOwnerId, PITCH));
        assertDenied(put("/api/v1/pitches/" + pitchId + "/opening-hours", otherOwnerId, NO_HOURS));

        assertThat(jdbc.sql("SELECT name FROM pitches").query(String.class).single()).isEqualTo("Arena");
        assertThat(jdbc.sql("SELECT count(*) FROM pitch_opening_hours").query(Integer.class).single()).isEqualTo(7);
    }

    @Test
    void ownerSeesOnlyOwnPitches() {
        assertThat(get("/api/v1/pitches/my", otherOwnerId)).hasStatusOk().bodyJson()
                .extractingPath("$.totalElements").isEqualTo(0);
        assertThat(get("/api/v1/pitches/my", ownerId)).hasStatusOk().bodyJson()
                .extractingPath("$.totalElements").isEqualTo(1);
    }

    @Test
    void administratorModeratesPitch() {
        String pitch = "/api/v1/admin/pitches/" + pitchId;

        assertProblem(post(pitch + "/approve", adminId, ""), 409, "INVALID_PITCH_STATE");
        assertProblem(post(pitch + "/reject", adminId, "{\"reason\": \" \"}"), 400, "VALIDATION_FAILED");
        assertThat(post(pitch + "/reject", adminId, "{\"reason\": \"Wrong address\"}")).hasStatusOk();
        assertThat(mvc.get().uri("/api/v1/pitches/" + pitchId)).hasStatus(404);

        assertThat(put("/api/v1/pitches/" + pitchId, ownerId, PITCH)).hasStatusOk();
        assertThat(get("/api/v1/admin/pitches", adminId)).bodyJson()
                .extractingPath("$.content[0].status").isEqualTo("PENDING_REVIEW");
        assertThat(post(pitch + "/approve", adminId, "")).hasStatusOk();
        assertThat(mvc.get().uri("/api/v1/pitches/" + pitchId)).hasStatusOk();
    }

    @Test
    void administratorBlocksUsersButNotSelf() {
        assertThat(post("/api/v1/admin/users/" + playerId + "/block", adminId, "")).hasStatusOk().bodyJson()
                .extractingPath("$.blocked").isEqualTo(true);
        assertThat(post("/api/v1/admin/users/" + playerId + "/unblock", adminId, "")).hasStatusOk().bodyJson()
                .extractingPath("$.blocked").isEqualTo(false);
        assertProblem(post("/api/v1/admin/users/" + adminId + "/block", adminId, ""), 409, "SELF_BLOCK_FORBIDDEN");
        assertProblem(post("/api/v1/admin/users/999/block", adminId, ""), 404, "USER_NOT_FOUND");
        assertThat(get("/api/v1/admin/users", adminId)).bodyJson()
                .extractingPath("$.totalElements").isEqualTo(4);
    }

    private void assertDenied(MvcTestResult result) {
        assertProblem(result, 403, "ACCESS_DENIED");
    }
}
