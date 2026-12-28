package kg.pitchbooking.booking;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import kg.pitchbooking.common.db.SqlState;
import kg.pitchbooking.common.error.ApiException;
import kg.pitchbooking.common.error.ErrorCode;
import kg.pitchbooking.common.time.TimeRange;
import kg.pitchbooking.pitch.Pitch;
import kg.pitchbooking.pitch.PitchService;
import kg.pitchbooking.user.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class BookingCreationService {

    static final int MAX_ATTEMPTS = 3;

    private static final Logger log = LoggerFactory.getLogger(BookingCreationService.class);

    private final BookingRepository bookingRepository;
    private final UserRepository userRepository;
    private final PitchService pitchService;
    private final BookingEventRecorder eventRecorder;
    private final TransactionTemplate transaction;
    private final Clock clock;

    public BookingCreationService(
            BookingRepository bookingRepository,
            UserRepository userRepository,
            PitchService pitchService,
            BookingEventRecorder eventRecorder,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this.bookingRepository = bookingRepository;
        this.userRepository = userRepository;
        this.pitchService = pitchService;
        this.eventRecorder = eventRecorder;
        this.transaction = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    /**
     * Not transactional on purpose: PostgreSQL aborts the whole transaction on a constraint violation or
     * a deadlock, so recovery is possible only in a new one.
     */
    public BookingCreation create(Long playerId, String idempotencyKey, BookingRequest request) {
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                return transaction.execute(status -> createInTransaction(playerId, idempotencyKey, request));
            } catch (DataAccessException ex) {
                switch (SqlState.of(ex)) {
                    // No backoff: PostgreSQL has already held the victim for deadlock_timeout.
                    case SqlState.DEADLOCK_DETECTED ->
                            log.warn("Deadlock while booking pitch {}, attempt {}", request.pitchId(), attempt);
                    case SqlState.EXCLUSION_VIOLATION, SqlState.UNIQUE_VIOLATION -> {
                        return replayOrReject(playerId, idempotencyKey, request);
                    }
                    default -> throw ex;
                }
            } catch (SlotTakenException ex) {
                return replayOrReject(playerId, idempotencyKey, request);
            }
        }
        return replayOrReject(playerId, idempotencyKey, request);
    }

    private BookingCreation createInTransaction(Long playerId, String idempotencyKey, BookingRequest request) {
        Optional<BookingCreation> replay = findReplay(playerId, idempotencyKey, request);
        if (replay.isPresent()) {
            return replay.get();
        }

        // The exclusion constraint alone is enough for correctness, but transactions inserting overlapping rows
        // wait for each other in a cycle and PostgreSQL resolves such deadlocks only once per second.
        // Queueing on the pitch row first keeps a popular slot fast.
        Pitch pitch = pitchService.getApprovedForUpdate(request.pitchId());
        Instant now = clock.instant();
        TimeRange range = request.range();
        BookingPolicy.validate(pitch, range, now);

        expireOverdue(pitch.getId(), range, now);
        if (!bookingRepository.findActiveOverlapping(pitch.getId(), range.start(), range.end(), now).isEmpty()) {
            throw new SlotTakenException();
        }

        var player = userRepository.getReferenceById(playerId);
        Booking booking = bookingRepository.saveAndFlush(new Booking(pitch, player, range, idempotencyKey, now));
        eventRecorder.record(BookingEvent.Type.CREATED, booking);
        return new BookingCreation(BookingResponse.from(booking), false);
    }

    /** The exclusion constraint knows nothing about time and still counts overdue pending bookings as active. */
    private void expireOverdue(Long pitchId, TimeRange range, Instant now) {
        List<Booking> overdue =
                bookingRepository.findOverdueOverlappingForUpdate(pitchId, range.start(), range.end(), now);
        for (Booking booking : overdue) {
            booking.expire(now);
            eventRecorder.record(BookingEvent.Type.EXPIRED, booking);
        }
        bookingRepository.flush();
    }

    /** A conflict may have been caused by a parallel request with the same key. That request's booking wins. */
    private BookingCreation replayOrReject(Long playerId, String idempotencyKey, BookingRequest request) {
        return transaction.execute(status -> findReplay(playerId, idempotencyKey, request))
                .orElseThrow(() -> new ApiException(
                        ErrorCode.SLOT_UNAVAILABLE, "The pitch is already booked for the requested time."));
    }

    private Optional<BookingCreation> findReplay(Long playerId, String idempotencyKey, BookingRequest request) {
        if (idempotencyKey == null) {
            return Optional.empty();
        }
        return bookingRepository.findByPlayerIdAndIdempotencyKey(playerId, idempotencyKey)
                .map(booking -> {
                    if (!booking.isSameRequest(request)) {
                        throw new ApiException(ErrorCode.IDEMPOTENCY_KEY_REUSED,
                                "The idempotency key was already used with a different request.");
                    }
                    return new BookingCreation(BookingResponse.from(booking), true);
                });
    }

    private static class SlotTakenException extends RuntimeException {
    }
}
