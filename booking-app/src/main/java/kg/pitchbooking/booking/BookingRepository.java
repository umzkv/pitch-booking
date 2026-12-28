package kg.pitchbooking.booking;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    /** Serializes status changes: a concurrent transaction waits here and then sees the committed status. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Booking b where b.id = :id")
    Optional<Booking> findByIdForUpdate(Long id);

    Optional<Booking> findByPlayerIdAndIdempotencyKey(Long playerId, String idempotencyKey);

    @EntityGraph(attributePaths = {"pitch", "player"})
    Page<Booking> findByPlayerId(Long playerId, Pageable pageable);

    @EntityGraph(attributePaths = {"pitch", "player"})
    Page<Booking> findByPitchId(Long pitchId, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select b from Booking b
            where b.pitch.id = :pitchId and b.status = PENDING and b.expiresAt <= :now
              and b.startAt < :endAt and b.endAt > :startAt
            order by b.id
            """)
    List<Booking> findOverdueOverlappingForUpdate(Long pitchId, Instant startAt, Instant endAt, Instant now);

    /** Bookings that occupy time. An overdue pending booking does not, even before the job has expired it. */
    @Query("""
            select b from Booking b
            where b.pitch.id = :pitchId
              and (b.status = CONFIRMED or b.status = PENDING and b.expiresAt > :now)
              and b.startAt < :endAt and b.endAt > :startAt
            """)
    List<Booking> findActiveOverlapping(Long pitchId, Instant startAt, Instant endAt, Instant now);

    /** SKIP LOCKED: a row locked by a confirmation or another instance is left for the next run. */
    @Query(nativeQuery = true, value = """
            SELECT * FROM bookings
            WHERE status = 'PENDING' AND expires_at <= :now
            ORDER BY expires_at
            LIMIT :limit
            FOR UPDATE SKIP LOCKED
            """)
    List<Booking> findOverdueForUpdate(Instant now, int limit);
}
