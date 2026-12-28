package kg.pitchbooking.booking;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class BookingExpirationJob {

    private static final Logger log = LoggerFactory.getLogger(BookingExpirationJob.class);
    private static final int BATCH_SIZE = 100;

    private final BookingService bookingService;

    public BookingExpirationJob(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    @Scheduled(fixedDelayString = "${app.booking.expiration-interval}")
    public void expireOverdueBookings() {
        int total = 0;
        int expired;
        do {
            expired = bookingService.expireOverdue(BATCH_SIZE);
            total += expired;
        } while (expired == BATCH_SIZE);
        if (total > 0) {
            log.info("Expired {} pending bookings", total);
        }
    }
}
