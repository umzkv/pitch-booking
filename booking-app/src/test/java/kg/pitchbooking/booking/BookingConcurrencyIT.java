package kg.pitchbooking.booking;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Timeout(60)
class BookingConcurrencyIT extends BookingIntegrationTest {

    private static final int THREADS = 50;
    private static final Duration HOUR = Duration.ofHours(1);

    private final ExecutorService executor = Executors.newFixedThreadPool(THREADS);

    @Autowired
    private BookingService bookingService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @AfterEach
    void stopExecutor() {
        executor.shutdownNow();
    }

    @Test
    void onlyOneOfFiftyParallelRequestsBooksSlot() throws Exception {
        List<Long> players = createPlayers(THREADS);

        List<Integer> statuses = runTogether(players.stream()
                .<Callable<Integer>>map(player -> () -> book(player, EVENING, HOUR).getResponse().getStatus())
                .toList());

        assertThat(statuses).filteredOn(status -> status == 201).hasSize(1);
        assertThat(statuses).filteredOn(status -> status == 409).hasSize(THREADS - 1);
        assertThat(countBookings("PENDING")).isEqualTo(1);
    }

    @Test
    void onlyOneRequestTakesOverOverdueSlot() throws Exception {
        bookSuccessfully(playerId, EVENING);
        clock.advance(Duration.ofMinutes(15));
        List<Long> players = createPlayers(20);

        List<Integer> statuses = runTogether(players.stream()
                .<Callable<Integer>>map(player -> () -> book(player, EVENING, HOUR).getResponse().getStatus())
                .toList());

        assertThat(statuses).filteredOn(status -> status == 201).hasSize(1);
        assertThat(statuses).filteredOn(status -> status == 409).hasSize(19);
        assertThat(countBookings("EXPIRED")).isEqualTo(1);
        assertThat(countBookings("PENDING")).isEqualTo(1);
    }

    @Test
    void partiallyOverlappingRequestsNeverProduceOverlap() throws Exception {
        List<Long> players = createPlayers(24);

        List<Integer> statuses = runTogether(IntStream.range(0, players.size())
                .<Callable<Integer>>mapToObj(i -> () -> {
                    Instant start = EVENING.plus(Duration.ofMinutes(30L * (i % 6)));
                    return book(players.get(i), start, HOUR).getResponse().getStatus();
                })
                .toList());

        assertThat(statuses).containsOnly(201, 409).contains(201);
        Integer overlaps = jdbc.sql("""
                        SELECT count(*) FROM bookings a JOIN bookings b
                          ON a.id < b.id AND a.pitch_id = b.pitch_id AND a.start_at < b.end_at AND b.start_at < a.end_at
                        WHERE a.status IN ('PENDING', 'CONFIRMED') AND b.status IN ('PENDING', 'CONFIRMED')
                        """)
                .query(Integer.class).single();
        assertThat(overlaps).isZero();
    }

    @Test
    void parallelRequestsWithSameIdempotencyKeyReturnSameBooking() throws Exception {
        List<Callable<Long>> requests = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            requests.add(() -> {
                var result = book(playerId, EVENING, HOUR, "same-key");
                assertThat(result.getResponse().getStatus()).isIn(200, 201);
                return idOf(result);
            });
        }

        assertThat(runTogether(requests)).containsOnly(currentBookingId());
        assertThat(countBookings("PENDING")).isEqualTo(1);
    }

    @RepeatedTest(10)
    void exactlyOneOfConfirmationAndExpirationWins() throws Exception {
        Long bookingId = bookSuccessfully(playerId, EVENING);
        clock.advance(Booking.PENDING_LIFETIME.minusNanos(1_000));

        List<Boolean> winners = runTogether(List.of(
                () -> post("/api/v1/bookings/" + bookingId + "/confirm", ownerId, "").getResponse().getStatus() == 200,
                () -> {
                    clock.advance(Duration.ofNanos(1_000));
                    return bookingService.expireOverdue(10) == 1;
                }));
        // The job skips a row locked by a confirmation that is about to be rejected, so it needs one more run.
        boolean expiredLater = bookingService.expireOverdue(10) == 1;

        boolean confirmed = winners.get(0);
        boolean expired = winners.get(1) || expiredLater;
        assertThat(confirmed).isNotEqualTo(expired);
        assertThat(statusOf(bookingId)).isEqualTo(confirmed ? "CONFIRMED" : "EXPIRED");
    }

    @Test
    void confirmationWaitsForRunningExpirationAndLoses() throws Exception {
        Long bookingId = bookSuccessfully(playerId, EVENING);

        Future<Integer> confirmation = new TransactionTemplate(transactionManager).execute(status -> {
            clock.advance(Booking.PENDING_LIFETIME);
            assertThat(bookingService.expireOverdue(10)).isEqualTo(1);
            // Back before the deadline: only the committed EXPIRED status can stop the confirmation now.
            clock.set(NOW);
            Future<Integer> waiting = executor.submit(() ->
                    post("/api/v1/bookings/" + bookingId + "/confirm", ownerId, "").getResponse().getStatus());
            awaitBlockedTransaction();
            return waiting;
        });

        assertThat(confirmation.get(10, SECONDS)).isEqualTo(409);
        assertThat(statusOf(bookingId)).isEqualTo("EXPIRED");
    }

    @Test
    void expirationSkipsBookingThatIsBeingConfirmed() {
        Long bookingId = bookSuccessfully(playerId, EVENING);

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            bookingService.confirm(bookingId, ownerId);
            clock.advance(Booking.PENDING_LIFETIME);
            assertThat(getFrom(executor.submit(() -> bookingService.expireOverdue(10)))).isZero();
        });

        assertThat(bookingService.expireOverdue(10)).isZero();
        assertThat(statusOf(bookingId)).isEqualTo("CONFIRMED");
    }

    private void awaitBlockedTransaction() {
        await().atMost(Duration.ofSeconds(10)).until(() -> getFrom(executor.submit(() -> jdbc.sql(
                        "SELECT count(*) FROM pg_stat_activity WHERE datname = current_database() AND wait_event_type = 'Lock'")
                .query(Integer.class).single())) > 0);
    }

    private <T> List<T> runTogether(List<Callable<T>> tasks) throws Exception {
        CyclicBarrier barrier = new CyclicBarrier(tasks.size());
        List<Future<T>> futures = new ArrayList<>();
        for (Callable<T> task : tasks) {
            futures.add(executor.submit(() -> {
                barrier.await(10, SECONDS);
                return task.call();
            }));
        }
        List<T> results = new ArrayList<>();
        for (Future<T> future : futures) {
            results.add(future.get(45, SECONDS));
        }
        return results;
    }

    private static <T> T getFrom(Future<T> future) {
        try {
            return future.get(10, SECONDS);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private Long currentBookingId() {
        return jdbc.sql("SELECT id FROM bookings").query(Long.class).single();
    }

    private List<Long> createPlayers(int count) {
        return IntStream.range(0, count)
                .mapToObj(i -> createUser("player" + i + "@example.com", "PLAYER"))
                .toList();
    }
}
