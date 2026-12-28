package kg.pitchbooking.common.outbox;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Plain SQL: an outbox is a queue and gains nothing from an entity lifecycle. */
@Repository
@Transactional(propagation = Propagation.MANDATORY)
public class OutboxRepository {

    private final JdbcClient jdbcClient;

    public OutboxRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public void add(OutboxEvent event, Instant createdAt) {
        jdbcClient.sql("""
                        INSERT INTO outbox_events (id, routing_key, payload, created_at)
                        VALUES (:id, :routingKey, :payload::jsonb, :createdAt)
                        """)
                .param("id", event.id())
                .param("routingKey", event.routingKey())
                .param("payload", event.payload())
                .param("createdAt", utc(createdAt))
                .update();
    }

    /** SKIP LOCKED lets several application instances publish different events in parallel. */
    public List<OutboxEvent> lockUnpublished(int limit) {
        return jdbcClient.sql("""
                        SELECT id, routing_key, payload::text AS payload
                        FROM outbox_events
                        WHERE published_at IS NULL
                        ORDER BY position
                        LIMIT :limit
                        FOR UPDATE SKIP LOCKED
                        """)
                .param("limit", limit)
                .query(OutboxEvent.class)
                .list();
    }

    public void markPublished(List<UUID> ids, Instant publishedAt) {
        jdbcClient.sql("UPDATE outbox_events SET published_at = :publishedAt WHERE id IN (:ids)")
                .param("publishedAt", utc(publishedAt))
                .param("ids", ids)
                .update();
    }

    public int deletePublishedBefore(Instant threshold) {
        return jdbcClient.sql("DELETE FROM outbox_events WHERE published_at < :threshold")
                .param("threshold", utc(threshold))
                .update();
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
