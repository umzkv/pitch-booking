package kg.pitchbooking.booking;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import kg.pitchbooking.common.outbox.OutboxPublisher;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class BookingEventIT extends BookingIntegrationTest {

    @Autowired
    private BookingService bookingService;

    @Autowired
    private OutboxPublisher outboxPublisher;

    @Test
    void recordsEventForEveryStatusChange() {
        Long confirmed = bookSuccessfully(playerId, EVENING);
        post("/api/v1/bookings/" + confirmed + "/confirm", ownerId, "");
        post("/api/v1/bookings/" + confirmed + "/cancel", playerId, "");
        bookSuccessfully(playerId, EVENING);
        clock.advance(Duration.ofMinutes(15));
        bookingService.expireOverdue(10);

        assertThat(routingKeys()).containsExactly(
                "booking.created", "booking.confirmed", "booking.cancelled", "booking.created", "booking.expired");
    }

    @Test
    void recordsExpirationCausedByNewBooking() {
        bookSuccessfully(playerId, EVENING);
        clock.advance(Duration.ofMinutes(15));
        bookSuccessfully(playerId, EVENING);

        assertThat(routingKeys()).containsExactly("booking.created", "booking.expired", "booking.created");
    }

    @Test
    void rejectedAndReplayedRequestsLeaveNoEvents() {
        book(playerId, EVENING, Duration.ofHours(1), "key");
        book(playerId, EVENING, Duration.ofHours(1), "key");
        book(playerId, EVENING, Duration.ofHours(1));

        assertThat(routingKeys()).containsExactly("booking.created");
    }

    @Test
    void eventContainsChatsOfBothSides() {
        put("/api/v1/users/me/telegram", ownerId, "{\"chatId\": 100}");
        put("/api/v1/users/me/telegram", playerId, "{\"chatId\": 200}");
        bookSuccessfully(playerId, EVENING);

        assertThat(jdbc.sql("""
                        SELECT concat_ws(' ', payload ->> 'type', payload ->> 'ownerChatId', payload ->> 'playerChatId',
                                         payload ->> 'startAt', payload ->> 'timeZone') FROM outbox_events
                        """).query(String.class).single())
                .isEqualTo("CREATED 100 200 2026-06-02T12:00:00Z Asia/Bishkek");
    }

    @Test
    void userLinksAndUnlinksTelegram() {
        assertThat(put("/api/v1/users/me/telegram", playerId, "{\"chatId\": 200}")).hasStatusOk().bodyJson()
                .extractingPath("$.telegramLinked").isEqualTo(true);
        assertThat(authorized(mvc.delete().uri("/api/v1/users/me/telegram"), playerId)).hasStatusOk().bodyJson()
                .extractingPath("$.telegramLinked").isEqualTo(false);
        assertProblem(put("/api/v1/users/me/telegram", playerId, "{\"chatId\": -5}"), 400, "VALIDATION_FAILED");
    }

    @Test
    void bookingAndOutboxSurviveUnavailableBroker() {
        bookSuccessfully(playerId, EVENING);

        outboxPublisher.publishPending();

        assertThat(jdbc.sql("SELECT count(*) FROM outbox_events WHERE published_at IS NULL")
                .query(Integer.class).single()).isEqualTo(1);
    }

    private List<String> routingKeys() {
        return jdbc.sql("SELECT routing_key FROM outbox_events ORDER BY position").query(String.class).list();
    }
}
