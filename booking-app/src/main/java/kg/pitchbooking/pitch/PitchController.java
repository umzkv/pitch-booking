package kg.pitchbooking.pitch;

import jakarta.validation.Valid;
import java.net.URI;
import kg.pitchbooking.common.web.PageQuery;
import kg.pitchbooking.common.web.PageResponse;
import kg.pitchbooking.user.CurrentUser;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/pitches")
public class PitchController {

    private final PitchService pitchService;

    public PitchController(PitchService pitchService) {
        this.pitchService = pitchService;
    }

    @PostMapping
    @PreAuthorize("hasRole('OWNER')")
    public ResponseEntity<PitchResponse> create(
            @AuthenticationPrincipal CurrentUser user, @Valid @RequestBody PitchRequest request) {
        PitchResponse pitch = pitchService.create(user.id(), request);
        return ResponseEntity.created(URI.create("/api/v1/pitches/" + pitch.id())).body(pitch);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('OWNER')")
    public PitchResponse update(
            @PathVariable Long id, @AuthenticationPrincipal CurrentUser user, @Valid @RequestBody PitchRequest request) {
        return pitchService.update(id, user.id(), request);
    }

    @PutMapping("/{id}/opening-hours")
    @PreAuthorize("hasRole('OWNER')")
    public PitchResponse replaceOpeningHours(
            @PathVariable Long id,
            @AuthenticationPrincipal CurrentUser user,
            @Valid @RequestBody OpeningHoursRequest request) {
        return pitchService.replaceOpeningHours(id, user.id(), request);
    }

    @GetMapping
    public PageResponse<PitchResponse> search(@Valid PitchSearchCriteria criteria, @Valid PageQuery page) {
        return pitchService.search(criteria, page);
    }

    @GetMapping("/my")
    @PreAuthorize("hasRole('OWNER')")
    public PageResponse<PitchResponse> findMine(@AuthenticationPrincipal CurrentUser user, @Valid PageQuery page) {
        return pitchService.findOwned(user.id(), page);
    }

    @GetMapping("/{id}")
    public PitchResponse get(
            @PathVariable Long id, @AuthenticationPrincipal CurrentUser user) {
        return pitchService.get(id, user == null ? null : user.id());
    }
}
