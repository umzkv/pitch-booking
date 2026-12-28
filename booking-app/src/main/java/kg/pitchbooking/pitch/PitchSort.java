package kg.pitchbooking.pitch;

import org.springframework.data.domain.Sort;

public enum PitchSort {
    // id makes the order unique, otherwise rows with equal keys may repeat or disappear between pages.
    // It follows the main direction so that one index serves both price orders.
    NAME(Sort.by("name", "id")),
    PRICE_ASC(Sort.by("pricePerHour", "id")),
    PRICE_DESC(Sort.by("pricePerHour", "id").descending());

    private final Sort sort;

    PitchSort(Sort sort) {
        this.sort = sort;
    }

    Sort toSort() {
        return sort;
    }
}
