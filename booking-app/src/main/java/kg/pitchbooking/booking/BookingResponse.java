package kg.pitchbooking.booking;

import java.math.BigDecimal;
import java.time.Instant;

public record BookingResponse(
        Long id,
        Long pitchId,
        String pitchName,
        Long playerId,
        String playerName,
        Instant startAt,
        Instant endAt,
        BookingStatus status,
        BigDecimal totalPrice,
        Instant expiresAt,
        CancelledBy cancelledBy,
        String cancellationReason,
        Instant createdAt) {

    static BookingResponse from(Booking booking) {
        return new BookingResponse(
                booking.getId(),
                booking.getPitch().getId(),
                booking.getPitch().getName(),
                booking.getPlayer().getId(),
                booking.getPlayer().getFullName(),
                booking.getStartAt(),
                booking.getEndAt(),
                booking.getStatus(),
                booking.getTotalPrice(),
                booking.getStatus() == BookingStatus.PENDING ? booking.getExpiresAt() : null,
                booking.getCancelledBy(),
                booking.getCancellationReason(),
                booking.getCreatedAt());
    }
}
