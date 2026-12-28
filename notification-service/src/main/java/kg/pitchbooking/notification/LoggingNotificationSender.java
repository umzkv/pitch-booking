package kg.pitchbooking.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Used for local runs without a Telegram bot. */
public class LoggingNotificationSender implements NotificationSender {

    private static final Logger log = LoggerFactory.getLogger(LoggingNotificationSender.class);

    @Override
    public void send(long chatId, String text) {
        log.info("Telegram is not configured, message for chat {}: {}", chatId, text);
    }
}
