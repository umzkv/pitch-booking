package kg.pitchbooking.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import kg.pitchbooking.IntegrationTest;
import kg.pitchbooking.common.db.SqlState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.dao.DataAccessException;

/** Goes around the Java checks to prove that PostgreSQL alone prevents double booking. */
class BookingConstraintIT extends IntegrationTest {

    private Long playerId;
    private Long pitchId;

    @BeforeEach
    void createBookedPitch() {
        Long ownerId = createUser("owner@example.com", "OWNER");
        playerId = createUser("player@example.com", "PLAYER");
        pitchId = createApprovedPitch(ownerId, "Arena", "2000");
    }

    @ParameterizedTest(name = "{2}")
    @CsvSource({
            "09:00, 10:30, overlaps the start",
            "11:30, 13:00, overlaps the end",
            "10:30, 11:30, inside",
            "09:00, 13:00, encloses",
            "10:00, 12:00, identical"
    })
    void rejectsOverlapWithActiveBooking(String start, String end, String description) {
        insert(pitchId, "10:00", "12:00", "CONFIRMED");

        assertThatThrownBy(() -> insert(pitchId, start, end, "PENDING"))
                .satisfies(ex -> assertThat(SqlState.of(ex)).isEqualTo(SqlState.EXCLUSION_VIOLATION));
    }

    @Test
    void acceptsAdjacentBookings() {
        insert(pitchId, "10:00", "12:00", "CONFIRMED");

        assertThatCode(() -> {
            insert(pitchId, "09:00", "10:00", "PENDING");
            insert(pitchId, "12:00", "13:00", "PENDING");
        }).doesNotThrowAnyException();
    }

    @Test
    void ignoresInactiveBookingsAndOtherPitches() {
        Long otherPitchId = createApprovedPitch(1L, "Other", "2000");
        insert(pitchId, "10:00", "12:00", "CANCELLED");
        insert(pitchId, "10:00", "12:00", "EXPIRED");

        assertThatCode(() -> {
            insert(pitchId, "10:00", "12:00", "PENDING");
            insert(otherPitchId, "10:00", "12:00", "PENDING");
        }).doesNotThrowAnyException();
    }

    @Test
    void rejectsReactivationIntoTakenSlot() {
        insert(pitchId, "10:00", "12:00", "CANCELLED");
        insert(pitchId, "10:00", "12:00", "CONFIRMED");

        assertThatThrownBy(() -> jdbc.sql("UPDATE bookings SET status = 'CONFIRMED' WHERE status = 'CANCELLED'").update())
                .satisfies(ex -> assertThat(SqlState.of(ex)).isEqualTo(SqlState.EXCLUSION_VIOLATION));
    }

    @Test
    void allowsOnlyOneOfParallelInsertsWithoutApplicationLocks() throws Exception {
        int threads = 5;
        CyclicBarrier barrier = new CyclicBarrier(threads);
        List<Future<String>> results = new ArrayList<>();
        try (ExecutorService executor = Executors.newFixedThreadPool(threads)) {
            for (int i = 0; i < threads; i++) {
                results.add(executor.submit(() -> {
                    barrier.await(10, TimeUnit.SECONDS);
                    try {
                        insert(pitchId, "10:00", "12:00", "PENDING");
                        return "inserted";
                    } catch (DataAccessException ex) {
                        return SqlState.of(ex);
                    }
                }));
            }
        }

        List<String> outcomes = new ArrayList<>();
        for (Future<String> result : results) {
            outcomes.add(result.get());
        }
        assertThat(outcomes).containsOnlyOnce("inserted")
                .isSubsetOf("inserted", SqlState.EXCLUSION_VIOLATION, SqlState.DEADLOCK_DETECTED);
    }

    private void insert(Long pitchId, String start, String end, String status) {
        jdbc.sql("""
                        INSERT INTO bookings (pitch_id, player_id, start_at, end_at, status, total_price, expires_at, created_at)
                        VALUES (:pitchId, :playerId, :start, :end, :status, 1, now(), now())
                        """)
                .param("pitchId", pitchId)
                .param("playerId", playerId)
                .param("start", OffsetDateTime.parse("2026-06-02T" + start + ":00Z"))
                .param("end", OffsetDateTime.parse("2026-06-02T" + end + ":00Z"))
                .param("status", status)
                .update();
    }
}
