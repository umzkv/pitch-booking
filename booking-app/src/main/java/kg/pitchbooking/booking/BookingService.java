package kg.pitchbooking.booking;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import kg.pitchbooking.common.error.ApiException;
import kg.pitchbooking.common.error.ErrorCode;
import kg.pitchbooking.common.web.PageQuery;
import kg.pitchbooking.common.web.PageResponse;
import kg.pitchbooking.pitch.PitchService;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class BookingService {

    private static final Sort NEWEST_FIRST = Sort.by("startAt", "id").descending();

    private final BookingRepository bookingRepository;
    private final PitchService pitchService;
    private final BookingEventRecorder eventRecorder;
    private final Clock clock;

    public BookingService(
            BookingRepository bookingRepository,
            PitchService pitchService,
            BookingEventRecorder eventRecorder,
            Clock clock) {
        this.bookingRepository = bookingRepository;
        this.pitchService = pitchService;
        this.eventRecorder = eventRecorder;
        this.clock = clock;
    }

    public BookingResponse get(Long bookingId, Long userId) {
        Booking booking = bookingRepository.findById(bookingId).orElseThrow(() -> bookingNotFound(bookingId));
        if (!booking.isMadeBy(userId) && !booking.getPitch().isOwnedBy(userId)) {
            throw accessDenied();
        }
        return BookingResponse.from(booking);
    }

    public PageResponse<BookingResponse> findByPlayer(Long playerId, PageQuery page) {
        return PageResponse.from(bookingRepository
                .findByPlayerId(playerId, page.toPageable(NEWEST_FIRST))
                .map(BookingResponse::from));
    }

    public PageResponse<BookingResponse> findByPitch(Long pitchId, Long ownerId, PageQuery page) {
        pitchService.getOwned(pitchId, ownerId);
        return PageResponse.from(bookingRepository
                .findByPitchId(pitchId, page.toPageable(NEWEST_FIRST))
                .map(BookingResponse::from));
    }

    @Transactional
    public BookingResponse confirm(Long bookingId, Long ownerId) {
        Booking booking = getForUpdate(bookingId);
        if (!booking.getPitch().isOwnedBy(ownerId)) {
            throw accessDenied();
        }
        booking.confirm(clock.instant());
        eventRecorder.record(BookingEvent.Type.CONFIRMED, booking);
        return BookingResponse.from(booking);
    }

    @Transactional
    public BookingResponse cancel(Long bookingId, Long userId, String reason) {
        Booking booking = getForUpdate(bookingId);
        Instant now = clock.instant();
        if (booking.isMadeBy(userId)) {
            booking.cancelByPlayer(reason, now);
        } else if (booking.getPitch().isOwnedBy(userId)) {
            booking.cancelByOwner(reason, now);
        } else {
            throw accessDenied();
        }
        eventRecorder.record(BookingEvent.Type.CANCELLED, booking);
        return BookingResponse.from(booking);
    }

    /** Returns the number of expired bookings, at most {@code batchSize}. */
    @Transactional
    public int expireOverdue(int batchSize) {
        Instant now = clock.instant();
        List<Booking> overdue = bookingRepository.findOverdueForUpdate(now, batchSize);
        for (Booking booking : overdue) {
            booking.expire(now);
            eventRecorder.record(BookingEvent.Type.EXPIRED, booking);
        }
        return overdue.size();
    }

    private Booking getForUpdate(Long bookingId) {
        return bookingRepository.findByIdForUpdate(bookingId).orElseThrow(() -> bookingNotFound(bookingId));
    }

    private static ApiException bookingNotFound(Long bookingId) {
        return new ApiException(ErrorCode.BOOKING_NOT_FOUND, "Booking %d not found.".formatted(bookingId));
    }

    private static ApiException accessDenied() {
        return new ApiException(ErrorCode.ACCESS_DENIED, "The booking belongs to another user.");
    }
}
