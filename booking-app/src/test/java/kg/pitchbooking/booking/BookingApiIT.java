package kg.pitchbooking.booking;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.EntityManagerFactory;
import java.time.Duration;
import java.time.Instant;
import kg.pitchbooking.common.web.PageQuery;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;

class BookingApiIT extends BookingIntegrationTest {

    private static final Duration HOUR = Duration.ofHours(1);

    @Autowired
    private BookingService bookingService;

    @Autowired
    private BookingExpirationJob expirationJob;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Test
    void createsPendingBookingWithCalculatedPrice() {
        assertThat(book(playerId, EVENING, Duration.ofMinutes(90)))
                .hasStatus(201)
                .hasHeader("Location", "/api/v1/bookings/1")
                .bodyJson()
                .isLenientlyEqualTo("""
                        {"id": 1, "status": "PENDING", "totalPrice": 3000.00,
                         "startAt": "2026-06-02T12:00:00Z", "endAt": "2026-06-02T13:30:00Z",
                         "expiresAt": "2026-06-01T06:15:00Z"}
                        """);
    }

    @Test
    void keepsPriceAfterPitchPriceChanges() {
        Long bookingId = bookSuccessfully(playerId, EVENING);

        assertThat(put("/api/v1/pitches/" + pitchId, ownerId, """
                {"name": "Arena", "address": "Bishkek", "surfaceType": "INDOOR", "pricePerHour": 9000}
                """)).hasStatusOk();

        assertThat(get("/api/v1/bookings/" + bookingId, playerId)).bodyJson()
                .extractingPath("$.totalPrice").isEqualTo(2000.00);
    }

    @Test
    void acceptsAdjacentSlotsAndRejectsOverlaps() {
        bookSuccessfully(playerId, EVENING);

        assertThat(book(playerId, EVENING.minus(HOUR), HOUR)).hasStatus(201);
        assertThat(book(playerId, EVENING.plus(HOUR), HOUR)).hasStatus(201);
        assertProblem(book(playerId, EVENING, HOUR), 409, "SLOT_UNAVAILABLE");
        assertProblem(book(playerId, EVENING.plus(Duration.ofMinutes(30)), HOUR), 409, "SLOT_UNAVAILABLE");
        assertProblem(book(playerId, EVENING.minus(HOUR), Duration.ofHours(3)), 409, "SLOT_UNAVAILABLE");
    }

    @Test
    void acceptsBookingAcrossMidnightAndRejectsItAfterClosing() {
        Instant elevenPm = Instant.parse("2026-06-02T17:00:00Z");

        assertThat(book(playerId, elevenPm, Duration.ofHours(3))).hasStatus(201);
        assertProblem(book(playerId, elevenPm.plus(Duration.ofHours(3)), HOUR), 400, "VALIDATION_FAILED");
    }

    @Test
    void rejectsInvalidRequests() {
        assertProblem(book(playerId, EVENING, Duration.ofMinutes(30)), 400, "VALIDATION_FAILED");
        assertProblem(book(playerId, EVENING, Duration.ofHours(-1)), 400, "VALIDATION_FAILED");
        assertProblem(book(playerId, NOW.minus(HOUR), HOUR), 400, "VALIDATION_FAILED");
        assertProblem(book(playerId, EVENING, HOUR, "x".repeat(101)), 400, "VALIDATION_FAILED");
        assertThat(post("/api/v1/bookings", playerId, "{\"pitchId\": 1")).hasStatus(400);
    }

    @Test
    void cannotBookUnapprovedPitch() {
        jdbc.sql("UPDATE pitches SET status = 'REJECTED'").update();

        assertProblem(book(playerId, EVENING, HOUR), 404, "PITCH_NOT_FOUND");
    }

    @Test
    void overduePendingBookingDoesNotHoldSlotBeforeJobRuns() {
        Long overdue = bookSuccessfully(playerId, EVENING);
        clock.advance(Duration.ofMinutes(15));

        Long replacement = bookSuccessfully(createUser("second@example.com", "PLAYER"), EVENING);

        assertThat(statusOf(overdue)).isEqualTo("EXPIRED");
        assertThat(statusOf(replacement)).isEqualTo("PENDING");
    }

    @Test
    void jobExpiresOnlyOverduePendingBookings() {
        Long overdue = bookSuccessfully(playerId, EVENING);
        Long confirmed = bookSuccessfully(playerId, EVENING.plus(HOUR));
        assertThat(post("/api/v1/bookings/" + confirmed + "/confirm", ownerId, "")).hasStatusOk();
        clock.advance(Duration.ofMinutes(10));
        Long fresh = bookSuccessfully(playerId, EVENING.minus(HOUR));
        clock.advance(Duration.ofMinutes(5));

        expirationJob.expireOverdueBookings();

        assertThat(statusOf(overdue)).isEqualTo("EXPIRED");
        assertThat(statusOf(confirmed)).isEqualTo("CONFIRMED");
        assertThat(statusOf(fresh)).isEqualTo("PENDING");
    }

    @Test
    void repeatedIdempotencyKeyReturnsOriginalBooking() {
        Long original = idOf(book(playerId, EVENING, HOUR, "key-1"));

        assertThat(book(playerId, EVENING, HOUR, "key-1"))
                .hasStatusOk()
                .bodyJson().extractingPath("$.id").isEqualTo(original.intValue());
        assertThat(countBookings("PENDING")).isEqualTo(1);
    }

    @Test
    void idempotencyKeyStillWorksAfterBookingTimeHasPassed() {
        Long original = idOf(book(playerId, EVENING, HOUR, "key-1"));
        clock.set(EVENING.plus(HOUR));

        assertThat(idOf(book(playerId, EVENING, HOUR, "key-1"))).isEqualTo(original);
    }

    @Test
    void idempotencyKeyCannotBeReusedForDifferentRequest() {
        book(playerId, EVENING, HOUR, "key-1");

        assertProblem(book(playerId, EVENING.plus(HOUR), HOUR, "key-1"), 409, "IDEMPOTENCY_KEY_REUSED");
    }

    @Test
    void differentPlayersMayUseSameIdempotencyKey() {
        Long secondPlayer = createUser("second@example.com", "PLAYER");

        assertThat(book(playerId, EVENING, HOUR, "key-1")).hasStatus(201);
        assertThat(book(secondPlayer, EVENING.plus(HOUR), HOUR, "key-1")).hasStatus(201);
    }

    @Test
    void ownerConfirmsOnlyOnce() {
        String confirm = "/api/v1/bookings/" + bookSuccessfully(playerId, EVENING) + "/confirm";

        assertThat(post(confirm, ownerId, "")).hasStatusOk().bodyJson()
                .extractingPath("$.status").isEqualTo("CONFIRMED");
        assertProblem(post(confirm, ownerId, ""), 409, "INVALID_BOOKING_STATE");
    }

    @Test
    void cancellationReleasesSlot() {
        Long bookingId = bookSuccessfully(playerId, EVENING);

        assertThat(post("/api/v1/bookings/" + bookingId + "/cancel", playerId, "")).hasStatusOk();

        assertThat(book(playerId, EVENING, HOUR)).hasStatus(201);
    }

    @Test
    void appliesDifferentCancellationRulesToPlayerAndOwner() {
        String cancel = "/api/v1/bookings/" + bookSuccessfully(playerId, EVENING) + "/cancel";
        clock.set(EVENING.minus(Duration.ofHours(5)));

        assertProblem(post(cancel, playerId, ""), 409, "CANCELLATION_TOO_LATE");
        assertProblem(post(cancel, ownerId, "{}"), 400, "VALIDATION_FAILED");
        assertThat(post(cancel, ownerId, "{\"reason\": \"Pitch is flooded\"}")).hasStatusOk().bodyJson()
                .isLenientlyEqualTo("""
                        {"status": "CANCELLED", "cancelledBy": "OWNER", "cancellationReason": "Pitch is flooded"}
                        """);
    }

    @Test
    void strangersHaveNoAccessToBooking() {
        String booking = "/api/v1/bookings/" + bookSuccessfully(playerId, EVENING);
        Long otherOwner = createUser("other-owner@example.com", "OWNER");
        createApprovedPitch(otherOwner, "Other arena", "1000");

        assertProblem(get(booking, otherOwner), 403, "ACCESS_DENIED");
        assertProblem(post(booking + "/confirm", otherOwner, ""), 403, "ACCESS_DENIED");
        assertProblem(post(booking + "/cancel", otherOwner, "{\"reason\": \"x\"}"), 403, "ACCESS_DENIED");
        assertProblem(get("/api/v1/pitches/" + pitchId + "/bookings", otherOwner), 403, "ACCESS_DENIED");
        assertThat(statusOf(1L)).isEqualTo("PENDING");
    }

    @Test
    void returnsNotFoundForMissingBooking() {
        assertProblem(get("/api/v1/bookings/999", playerId), 404, "BOOKING_NOT_FOUND");
    }

    @Test
    void listsBookingsForPlayerAndOwner() {
        bookSuccessfully(playerId, EVENING);
        bookSuccessfully(createUser("second@example.com", "PLAYER"), EVENING.plus(HOUR));

        assertThat(get("/api/v1/bookings/my", playerId)).hasStatusOk().bodyJson()
                .extractingPath("$.totalElements").isEqualTo(1);
        assertThat(get("/api/v1/pitches/" + pitchId + "/bookings", ownerId)).hasStatusOk().bodyJson()
                .extractingPath("$.totalElements").isEqualTo(2);
    }

    @Test
    void listsBookingsWithSingleQuery() {
        bookSuccessfully(playerId, EVENING);
        bookSuccessfully(playerId, EVENING.plus(HOUR));
        var statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();

        assertThat(bookingService.findByPlayer(playerId, new PageQuery(0, 20)).content()).hasSize(2);

        assertThat(statistics.getPrepareStatementCount()).isEqualTo(1);
    }

    @Test
    void availabilityIsEmptyOnClosedDayAndMissingForUnknownPitch() {
        jdbc.sql("DELETE FROM pitch_opening_hours WHERE day_of_week = 'TUESDAY'").update();

        assertThat(mvc.get().uri("/api/v1/pitches/" + pitchId + "/availability?date=2026-06-02"))
                .hasStatusOk().bodyJson().extractingPath("$.slots").asArray().isEmpty();
        assertThat(mvc.get().uri("/api/v1/pitches/999/availability?date=2026-06-02")).hasStatus(404);
        assertThat(mvc.get().uri("/api/v1/pitches/" + pitchId + "/availability?date=tomorrow")).hasStatus(400);
    }

    @ParameterizedTest
    @CsvSource({"2026-05-30, 400", "2026-05-31, 200", "2026-07-01, 200", "2026-07-02, 400", "+999999999-12-31, 400"})
    void availabilityIsLimitedToBookableDates(String date, int status) {
        assertThat(mvc.get().uri("/api/v1/pitches/" + pitchId + "/availability?date={date}", date)).hasStatus(status);
    }

    @Test
    void availabilityReflectsBookingsAndOpeningAfterMidnight() {
        bookSuccessfully(playerId, EVENING);

        var body = assertThat(mvc.get().uri("/api/v1/pitches/" + pitchId + "/availability?date=2026-06-02"))
                .hasStatusOk().bodyJson();
        body.extractingPath("$.slots.length()").isEqualTo(36);
        body.extractingPath("$.slots[?(@.available == false)].startAt").asArray()
                .containsExactly("2026-06-02T12:00:00Z", "2026-06-02T12:30:00Z");
        body.extractingPath("$.slots[35].endAt").isEqualTo("2026-06-02T20:00:00Z");
    }

    @Test
    void availabilityIgnoresOverdueBookingsAndHidesPastSlots() {
        bookSuccessfully(playerId, NOW.plus(HOUR));
        clock.advance(Duration.ofMinutes(15));

        assertThat(mvc.get().uri("/api/v1/pitches/" + pitchId + "/availability?date=2026-06-01"))
                .bodyJson()
                .extractingPath("$.slots[?(@.available == true)].startAt").asArray()
                .startsWith("2026-06-01T06:30:00Z", "2026-06-01T07:00:00Z")
                .hasSize(27);
    }
}
