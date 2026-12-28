package kg.pitchbooking.pitch;

import jakarta.validation.Valid;
import kg.pitchbooking.common.web.PageQuery;
import kg.pitchbooking.common.web.PageResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/pitches")
public class PitchModerationController {

    private final PitchService pitchService;

    public PitchModerationController(PitchService pitchService) {
        this.pitchService = pitchService;
    }

    @GetMapping
    public PageResponse<PitchResponse> findByStatus(
            @RequestParam(defaultValue = "PENDING_REVIEW") PitchStatus status, @Valid PageQuery page) {
        return pitchService.findByStatus(status, page);
    }

    @PostMapping("/{id}/approve")
    public PitchResponse approve(@PathVariable Long id) {
        return pitchService.approve(id);
    }

    @PostMapping("/{id}/reject")
    public PitchResponse reject(@PathVariable Long id, @Valid @RequestBody RejectPitchRequest request) {
        return pitchService.reject(id, request.reason());
    }
}
