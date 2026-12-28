package kg.pitchbooking.booking;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import kg.pitchbooking.common.error.ApiException;
import kg.pitchbooking.common.error.ErrorCode;
import kg.pitchbooking.common.time.TimeRange;
import kg.pitchbooking.pitch.Pitch;
import kg.pitchbooking.user.User;

@Entity
@Table(name = "bookings")
public class Booking {

    static final Duration PENDING_LIFETIME = Duration.ofMinutes(15);
    static final Duration PLAYER_CANCELLATION_NOTICE = Duration.ofHours(6);

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    private Pitch pitch;

    @ManyToOne(fetch = FetchType.LAZY)
    private User player;

    private Instant startAt;
    private Instant endAt;

    @Enumerated(EnumType.STRING)
    private BookingStatus status;

    private BigDecimal totalPrice;
    private Instant expiresAt;
    private String idempotencyKey;

    @Enumerated(EnumType.STRING)
    private CancelledBy cancelledBy;

    private String cancellationReason;
    private Instant createdAt;

    protected Booking() {
    }

    public Booking(Pitch pitch, User player, TimeRange range, String idempotencyKey, Instant now) {
        this.pitch = pitch;
        this.player = player;
        this.startAt = range.start();
        this.endAt = range.end();
        this.idempotencyKey = idempotencyKey;
        this.status = BookingStatus.PENDING;
        this.totalPrice = BookingPolicy.totalPrice(pitch.getPricePerHour(), range.duration());
        this.createdAt = now;
        Instant deadline = now.plus(PENDING_LIFETIME);
        // A booking that starts sooner than in 15 minutes must not stay pending after the game has begun.
        this.expiresAt = deadline.isBefore(startAt) ? deadline : startAt;
    }

    public void confirm(Instant now) {
        if (status == BookingStatus.PENDING && isOverdue(now)) {
            throw new ApiException(ErrorCode.INVALID_BOOKING_STATE, "The booking has expired.");
        }
        changeStatus(BookingStatus.CONFIRMED);
    }

    public void expire(Instant now) {
        if (!isOverdue(now)) {
            throw new IllegalStateException("Booking %d is not overdue yet".formatted(id));
        }
        changeStatus(BookingStatus.EXPIRED);
    }

    public void cancelByPlayer(String reason, Instant now) {
        requireTransition(BookingStatus.CANCELLED);
        if (now.isAfter(startAt.minus(PLAYER_CANCELLATION_NOTICE))) {
            throw new ApiException(ErrorCode.CANCELLATION_TOO_LATE,
                    "A player can cancel a booking no later than 6 hours before it starts.");
        }
        cancel(CancelledBy.PLAYER, reason);
    }

    public void cancelByOwner(String reason, Instant now) {
        if (reason == null || reason.isBlank()) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "An owner must provide a cancellation reason.");
        }
        requireTransition(BookingStatus.CANCELLED);
        if (!now.isBefore(startAt)) {
            throw new ApiException(ErrorCode.CANCELLATION_TOO_LATE,
                    "An owner can cancel a booking only before it starts.");
        }
        cancel(CancelledBy.OWNER, reason);
    }

    private void cancel(CancelledBy initiator, String reason) {
        changeStatus(BookingStatus.CANCELLED);
        cancelledBy = initiator;
        cancellationReason = reason;
    }

    private void changeStatus(BookingStatus target) {
        requireTransition(target);
        status = target;
    }

    private void requireTransition(BookingStatus target) {
        if (!status.canChangeTo(target)) {
            throw new ApiException(ErrorCode.INVALID_BOOKING_STATE,
                    "A booking cannot change from %s to %s.".formatted(status, target));
        }
    }

    private boolean isOverdue(Instant now) {
        return !now.isBefore(expiresAt);
    }

    public boolean isMadeBy(Long userId) {
        return player.getId().equals(userId);
    }

    boolean isSameRequest(BookingRequest request) {
        return pitch.getId().equals(request.pitchId())
                && startAt.equals(request.startAt())
                && endAt.equals(request.endAt());
    }

    public Long getId() {
        return id;
    }

    public Pitch getPitch() {
        return pitch;
    }

    public User getPlayer() {
        return player;
    }

    public Instant getStartAt() {
        return startAt;
    }

    public Instant getEndAt() {
        return endAt;
    }

    public BookingStatus getStatus() {
        return status;
    }

    public BigDecimal getTotalPrice() {
        return totalPrice;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public CancelledBy getCancelledBy() {
        return cancelledBy;
    }

    public String getCancellationReason() {
        return cancellationReason;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
