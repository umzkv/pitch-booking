package kg.pitchbooking.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import kg.pitchbooking.common.error.ApiException;
import kg.pitchbooking.common.error.ErrorCode;
import kg.pitchbooking.pitch.PitchService;
import kg.pitchbooking.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.PlatformTransactionManager;

/** Only the retry limit is checked here. Real locking is covered by BookingConcurrencyIT. */
class BookingRetryTest {

    private static final BookingRequest REQUEST = new BookingRequest(
            1L, Instant.parse("2026-06-01T10:00:00Z"), Instant.parse("2026-06-01T11:00:00Z"));

    private final PitchService pitchService = mock();
    private final BookingCreationService service = new BookingCreationService(
            mock(BookingRepository.class), mock(UserRepository.class), pitchService,
            mock(BookingEventRecorder.class), mock(PlatformTransactionManager.class), Clock.systemUTC());

    @Test
    void stopsRetryingAfterLimitedNumberOfDeadlocks() {
        when(pitchService.getApprovedForUpdate(any())).thenThrow(
                new CannotAcquireLockException("deadlock", new SQLException("deadlock detected", "40P01")));

        assertThatThrownBy(() -> service.create(1L, null, REQUEST))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.SLOT_UNAVAILABLE));
        verify(pitchService, times(BookingCreationService.MAX_ATTEMPTS)).getApprovedForUpdate(any());
    }

    @Test
    void doesNotRetryOtherDatabaseErrors() {
        var failure = new DataAccessResourceFailureException("down", new SQLException("connection failure", "08006"));
        when(pitchService.getApprovedForUpdate(any())).thenThrow(failure);

        assertThatThrownBy(() -> service.create(1L, null, REQUEST)).isSameAs(failure);
        verify(pitchService, times(1)).getApprovedForUpdate(any());
    }
}
