package kg.pitchbooking.booking;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.time.LocalDate;
import kg.pitchbooking.common.web.PageQuery;
import kg.pitchbooking.common.web.PageResponse;
import kg.pitchbooking.user.CurrentUser;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class BookingController {

    private final BookingCreationService bookingCreationService;
    private final BookingService bookingService;
    private final AvailabilityService availabilityService;

    public BookingController(
            BookingCreationService bookingCreationService,
            BookingService bookingService,
            AvailabilityService availabilityService) {
        this.bookingCreationService = bookingCreationService;
        this.bookingService = bookingService;
        this.availabilityService = availabilityService;
    }

    @PostMapping("/bookings")
    @PreAuthorize("hasRole('PLAYER')")
    public ResponseEntity<BookingResponse> create(
            @AuthenticationPrincipal CurrentUser user,
            @RequestHeader(name = "Idempotency-Key", required = false)
            @Size(min = 1, max = 100) String idempotencyKey,
            @Valid @RequestBody BookingRequest request) {
        BookingCreation creation = bookingCreationService.create(user.id(), idempotencyKey, request);
        if (creation.replayed()) {
            return ResponseEntity.ok(creation.booking());
        }
        URI location = URI.create("/api/v1/bookings/" + creation.booking().id());
        return ResponseEntity.created(location).body(creation.booking());
    }

    @GetMapping("/bookings/my")
    @PreAuthorize("hasRole('PLAYER')")
    public PageResponse<BookingResponse> findMine(@AuthenticationPrincipal CurrentUser user, @Valid PageQuery page) {
        return bookingService.findByPlayer(user.id(), page);
    }

    @GetMapping("/bookings/{id}")
    public BookingResponse get(@PathVariable Long id, @AuthenticationPrincipal CurrentUser user) {
        return bookingService.get(id, user.id());
    }

    @PostMapping("/bookings/{id}/confirm")
    @PreAuthorize("hasRole('OWNER')")
    public BookingResponse confirm(@PathVariable Long id, @AuthenticationPrincipal CurrentUser user) {
        return bookingService.confirm(id, user.id());
    }

    @PostMapping("/bookings/{id}/cancel")
    public BookingResponse cancel(
            @PathVariable Long id,
            @AuthenticationPrincipal CurrentUser user,
            @Valid @RequestBody(required = false) CancelBookingRequest request) {
        return bookingService.cancel(id, user.id(), request == null ? null : request.reason());
    }

    @GetMapping("/pitches/{pitchId}/bookings")
    @PreAuthorize("hasRole('OWNER')")
    public PageResponse<BookingResponse> findByPitch(
            @PathVariable Long pitchId, @AuthenticationPrincipal CurrentUser user, @Valid PageQuery page) {
        return bookingService.findByPitch(pitchId, user.id(), page);
    }

    @GetMapping("/pitches/{pitchId}/availability")
    public AvailabilityResponse getAvailability(@PathVariable Long pitchId, @RequestParam LocalDate date) {
        return availabilityService.getAvailability(pitchId, date);
    }
}
