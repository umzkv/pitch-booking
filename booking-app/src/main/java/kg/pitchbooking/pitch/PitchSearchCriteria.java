package kg.pitchbooking.pitch;

import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import org.springframework.data.jpa.domain.Specification;

public record PitchSearchCriteria(
        @Size(max = 100) String name,
        SurfaceType surfaceType,
        @PositiveOrZero BigDecimal minPrice,
        @PositiveOrZero BigDecimal maxPrice,
        PitchSort sort) {

    public PitchSearchCriteria {
        if (sort == null) {
            sort = PitchSort.NAME;
        }
    }

    Specification<Pitch> toSpecification() {
        Specification<Pitch> spec = (pitch, query, cb) -> cb.equal(pitch.get("status"), PitchStatus.APPROVED);
        if (name != null && !name.isBlank()) {
            String pattern = "%" + escapeLike(name.strip().toLowerCase()) + "%";
            spec = spec.and((pitch, query, cb) -> cb.like(cb.lower(pitch.get("name")), pattern, '\\'));
        }
        if (surfaceType != null) {
            spec = spec.and((pitch, query, cb) -> cb.equal(pitch.get("surfaceType"), surfaceType));
        }
        if (minPrice != null) {
            spec = spec.and((pitch, query, cb) -> cb.greaterThanOrEqualTo(pitch.get("pricePerHour"), minPrice));
        }
        if (maxPrice != null) {
            spec = spec.and((pitch, query, cb) -> cb.lessThanOrEqualTo(pitch.get("pricePerHour"), maxPrice));
        }
        return spec;
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
