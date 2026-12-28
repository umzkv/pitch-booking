package kg.pitchbooking.booking;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.io.UnsupportedEncodingException;
import java.time.Duration;
import java.time.Instant;
import kg.pitchbooking.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

abstract class BookingIntegrationTest extends IntegrationTest {

    /** Next day, 18:00 in Bishkek. */
    static final Instant EVENING = Instant.parse("2026-06-02T12:00:00Z");

    Long ownerId;
    Long playerId;
    Long pitchId;

    @BeforeEach
    void createParticipants() {
        ownerId = createUser("owner@example.com", "OWNER");
        playerId = createUser("player@example.com", "PLAYER");
        pitchId = createApprovedPitch(ownerId, "Arena", "2000.00");
    }

    MvcTestResult book(Long userId, Instant start, Duration duration) {
        return book(userId, start, duration, null);
    }

    MvcTestResult book(Long userId, Instant start, Duration duration, String idempotencyKey) {
        var request = authorized(mvc.post().uri("/api/v1/bookings"), userId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"pitchId": %d, "startAt": "%s", "endAt": "%s"}
                        """.formatted(pitchId, start, start.plus(duration)));
        if (idempotencyKey != null) {
            request.header("Idempotency-Key", idempotencyKey);
        }
        return request.exchange();
    }

    Long bookSuccessfully(Long userId, Instant start) {
        MvcTestResult result = book(userId, start, Duration.ofHours(1));
        assertThat(result).hasStatus(201);
        return idOf(result);
    }

    static Long idOf(MvcTestResult result) {
        try {
            return JsonPath.parse(result.getResponse().getContentAsString()).read("$.id", Long.class);
        } catch (UnsupportedEncodingException ex) {
            throw new IllegalStateException(ex);
        }
    }

    String statusOf(Long bookingId) {
        return jdbc.sql("SELECT status FROM bookings WHERE id = ?").param(bookingId).query(String.class).single();
    }

    int countBookings(String status) {
        return jdbc.sql("SELECT count(*) FROM bookings WHERE status = ?").param(status).query(Integer.class).single();
    }
}
