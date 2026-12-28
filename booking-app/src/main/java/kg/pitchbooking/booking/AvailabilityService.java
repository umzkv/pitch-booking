package kg.pitchbooking.booking;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import kg.pitchbooking.common.error.ApiException;
import kg.pitchbooking.common.error.ErrorCode;
import kg.pitchbooking.common.time.TimeRange;
import kg.pitchbooking.pitch.Pitch;
import kg.pitchbooking.pitch.PitchService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AvailabilityService {

    private final PitchService pitchService;
    private final BookingRepository bookingRepository;
    private final Clock clock;

    public AvailabilityService(PitchService pitchService, BookingRepository bookingRepository, Clock clock) {
        this.pitchService = pitchService;
        this.bookingRepository = bookingRepository;
        this.clock = clock;
    }

    /** Slots of the opening that starts on the given date, including its part after midnight. */
    @Transactional(readOnly = true)
    public AvailabilityResponse getAvailability(Long pitchId, LocalDate date) {
        Pitch pitch = pitchService.getApproved(pitchId);
        requireBookableDate(date, LocalDate.ofInstant(clock.instant(), pitch.getTimeZone()));
        List<AvailabilityResponse.Slot> slots = pitch.schedule().openingOn(date)
                .map(opening -> splitIntoSlots(pitchId, opening))
                .orElse(List.of());
        return new AvailabilityResponse(date, pitch.getTimeZone(), slots);
    }

    /** Yesterday is allowed because its opening may still be running after midnight. */
    private static void requireBookableDate(LocalDate date, LocalDate today) {
        LocalDate lastDate = today.plusDays(BookingPolicy.MAX_ADVANCE.toDays());
        if (date.isBefore(today.minusDays(1)) || date.isAfter(lastDate)) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED,
                    "Availability can be requested from yesterday up to 30 days ahead.");
        }
    }

    private List<AvailabilityResponse.Slot> splitIntoSlots(Long pitchId, TimeRange opening) {
        Instant now = clock.instant();
        List<TimeRange> booked = bookingRepository
                .findActiveOverlapping(pitchId, opening.start(), opening.end(), now).stream()
                .map(booking -> new TimeRange(booking.getStartAt(), booking.getEndAt()))
                .toList();

        List<AvailabilityResponse.Slot> slots = new ArrayList<>();
        Instant start = opening.start();
        while (start.isBefore(opening.end())) {
            TimeRange slot = new TimeRange(start, start.plus(BookingPolicy.SLOT));
            boolean available = start.isAfter(now) && booked.stream().noneMatch(slot::overlaps);
            slots.add(new AvailabilityResponse.Slot(slot.start(), slot.end(), available));
            start = slot.end();
        }
        return slots;
    }
}
