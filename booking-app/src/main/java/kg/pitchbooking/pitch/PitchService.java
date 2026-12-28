package kg.pitchbooking.pitch;

import static kg.pitchbooking.pitch.PitchSearchCacheConfig.PITCH_SEARCH;

import java.time.Clock;
import java.util.List;
import kg.pitchbooking.common.error.ApiException;
import kg.pitchbooking.common.error.ErrorCode;
import kg.pitchbooking.common.web.PageQuery;
import kg.pitchbooking.common.web.PageResponse;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class PitchService {

    private final PitchRepository pitchRepository;
    private final Clock clock;

    public PitchService(PitchRepository pitchRepository, Clock clock) {
        this.pitchRepository = pitchRepository;
        this.clock = clock;
    }

    @Transactional
    public PitchResponse create(Long ownerId, PitchRequest request) {
        Pitch pitch = pitchRepository.save(new Pitch(ownerId, request, clock.instant()));
        return PitchResponse.from(pitch);
    }

    @Transactional
    @CacheEvict(cacheNames = PITCH_SEARCH, allEntries = true)
    public PitchResponse update(Long pitchId, Long ownerId, PitchRequest request) {
        Pitch pitch = getOwned(pitchId, ownerId);
        pitch.update(request);
        return PitchResponse.from(pitch);
    }

    @Transactional
    @CacheEvict(cacheNames = PITCH_SEARCH, allEntries = true)
    public PitchResponse replaceOpeningHours(Long pitchId, Long ownerId, OpeningHoursRequest request) {
        Pitch pitch = getOwned(pitchId, ownerId);
        List<OpeningHours> openingHours = request.openingHours().stream()
                .map(OpeningHoursDto::toOpeningHours)
                .toList();
        pitch.replaceOpeningHours(openingHours);
        return PitchResponse.from(pitch);
    }

    /** Free-text searches rarely repeat, so caching them would only fill Redis. */
    @Cacheable(cacheNames = PITCH_SEARCH, key = "{#criteria, #page}", condition = "#criteria.name() == null")
    public PageResponse<PitchResponse> search(PitchSearchCriteria criteria, PageQuery page) {
        return PageResponse.from(pitchRepository
                .findAll(criteria.toSpecification(), page.toPageable(criteria.sort().toSort()))
                .map(PitchResponse::from));
    }

    public PageResponse<PitchResponse> findOwned(Long ownerId, PageQuery page) {
        return PageResponse.from(pitchRepository
                .findByOwnerId(ownerId, page.toPageable(Sort.by("id")))
                .map(PitchResponse::from));
    }

    public Pitch getApproved(Long pitchId) {
        return pitchRepository.findById(pitchId)
                .filter(Pitch::isApproved)
                .orElseThrow(() -> pitchNotFound(pitchId));
    }

    /** Holds the pitch row until the end of the caller's transaction. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Pitch getApprovedForUpdate(Long pitchId) {
        return pitchRepository.findByIdForUpdate(pitchId)
                .filter(Pitch::isApproved)
                .orElseThrow(() -> pitchNotFound(pitchId));
    }

    /** Pitches that are not approved are visible only to their owner. */
    public PitchResponse get(Long pitchId, Long viewerId) {
        return pitchRepository.findById(pitchId)
                .filter(pitch -> pitch.isApproved() || pitch.isOwnedBy(viewerId))
                .map(PitchResponse::from)
                .orElseThrow(() -> pitchNotFound(pitchId));
    }

    public PageResponse<PitchResponse> findByStatus(PitchStatus status, PageQuery page) {
        return PageResponse.from(pitchRepository
                .findByStatus(status, page.toPageable(Sort.by("id")))
                .map(PitchResponse::from));
    }

    @Transactional
    @CacheEvict(cacheNames = PITCH_SEARCH, allEntries = true)
    public PitchResponse approve(Long pitchId) {
        Pitch pitch = getPitch(pitchId);
        pitch.approve();
        return PitchResponse.from(pitch);
    }

    @Transactional
    @CacheEvict(cacheNames = PITCH_SEARCH, allEntries = true)
    public PitchResponse reject(Long pitchId, String reason) {
        Pitch pitch = getPitch(pitchId);
        pitch.reject(reason);
        return PitchResponse.from(pitch);
    }

    public Pitch getOwned(Long pitchId, Long ownerId) {
        Pitch pitch = getPitch(pitchId);
        if (!pitch.isOwnedBy(ownerId)) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "The pitch belongs to another owner.");
        }
        return pitch;
    }

    private Pitch getPitch(Long pitchId) {
        return pitchRepository.findById(pitchId).orElseThrow(() -> pitchNotFound(pitchId));
    }

    private static ApiException pitchNotFound(Long pitchId) {
        return new ApiException(ErrorCode.PITCH_NOT_FOUND, "Pitch %d not found.".formatted(pitchId));
    }
}
