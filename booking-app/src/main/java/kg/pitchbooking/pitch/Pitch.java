package kg.pitchbooking.pitch;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import kg.pitchbooking.common.error.ApiException;
import kg.pitchbooking.common.error.ErrorCode;

@Entity
@Table(name = "pitches")
public class Pitch {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long ownerId;
    private String name;
    private String description;
    private String address;

    @Enumerated(EnumType.STRING)
    private SurfaceType surfaceType;

    private BigDecimal pricePerHour;
    private ZoneId timeZone;

    @Enumerated(EnumType.STRING)
    private PitchStatus status;

    private String rejectionReason;

    @ElementCollection
    @CollectionTable(name = "pitch_opening_hours", joinColumns = @JoinColumn(name = "pitch_id"))
    private Set<OpeningHours> openingHours = new HashSet<>();

    @Version
    private long version;

    private Instant createdAt;

    protected Pitch() {
    }

    public Pitch(Long ownerId, PitchRequest details, Instant createdAt) {
        this.ownerId = ownerId;
        this.createdAt = createdAt;
        this.status = PitchStatus.PENDING_REVIEW;
        applyDetails(details);
    }

    public void update(PitchRequest details) {
        applyDetails(details);
        if (status == PitchStatus.REJECTED) {
            status = PitchStatus.PENDING_REVIEW;
            rejectionReason = null;
        }
    }

    public void approve() {
        requireStatusOtherThan(PitchStatus.APPROVED);
        status = PitchStatus.APPROVED;
        rejectionReason = null;
    }

    /** Also takes down a pitch that was approved earlier. */
    public void reject(String reason) {
        requireStatusOtherThan(PitchStatus.REJECTED);
        status = PitchStatus.REJECTED;
        rejectionReason = reason;
    }

    private void requireStatusOtherThan(PitchStatus target) {
        if (status == target) {
            throw new ApiException(ErrorCode.INVALID_PITCH_STATE, "The pitch is already %s.".formatted(target));
        }
    }

    public void replaceOpeningHours(Collection<OpeningHours> newHours) {
        openingHours.clear();
        openingHours.addAll(newHours);
    }

    public OpeningSchedule schedule() {
        return new OpeningSchedule(openingHours, timeZone);
    }

    private void applyDetails(PitchRequest details) {
        this.name = details.name();
        this.description = details.description();
        this.address = details.address();
        this.surfaceType = details.surfaceType();
        this.pricePerHour = details.pricePerHour();
        this.timeZone = details.timeZone();
    }

    public boolean isOwnedBy(Long userId) {
        return ownerId.equals(userId);
    }

    public boolean isApproved() {
        return status == PitchStatus.APPROVED;
    }

    public Long getId() {
        return id;
    }

    public Long getOwnerId() {
        return ownerId;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public String getAddress() {
        return address;
    }

    public SurfaceType getSurfaceType() {
        return surfaceType;
    }

    public BigDecimal getPricePerHour() {
        return pricePerHour;
    }

    public ZoneId getTimeZone() {
        return timeZone;
    }

    public PitchStatus getStatus() {
        return status;
    }

    public String getRejectionReason() {
        return rejectionReason;
    }

    public Set<OpeningHours> getOpeningHours() {
        return Collections.unmodifiableSet(openingHours);
    }
}
