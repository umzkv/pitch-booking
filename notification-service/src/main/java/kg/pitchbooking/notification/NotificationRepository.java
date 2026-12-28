package kg.pitchbooking.notification;

import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class NotificationRepository {

    private final JdbcClient jdbcClient;

    public NotificationRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    /** Returns false for a known event. Waits if the same event is being processed by another transaction. */
    public boolean addIfAbsent(UUID eventId, long chatId) {
        return jdbcClient.sql("""
                        INSERT INTO notifications (event_id, chat_id, status) VALUES (:eventId, :chatId, 'SENT')
                        ON CONFLICT (event_id) DO NOTHING
                        """)
                .param("eventId", eventId)
                .param("chatId", chatId)
                .update() == 1;
    }

    public void markUndeliverable(UUID eventId) {
        jdbcClient.sql("UPDATE notifications SET status = 'UNDELIVERABLE' WHERE event_id = :eventId")
                .param("eventId", eventId)
                .update();
    }
}
