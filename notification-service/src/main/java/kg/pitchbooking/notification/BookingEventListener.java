package kg.pitchbooking.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class BookingEventListener {

    private static final Logger log = LoggerFactory.getLogger(BookingEventListener.class);

    private final NotificationRepository notificationRepository;
    private final NotificationSender notificationSender;

    public BookingEventListener(NotificationRepository notificationRepository, NotificationSender notificationSender) {
        this.notificationRepository = notificationRepository;
        this.notificationSender = notificationSender;
    }

    /**
     * The event is recorded before the message is sent, and a failure rolls the record back so that a retry can
     * send it again. A crash between sending and committing still causes a duplicate: Telegram has no idempotency
     * key, so exactly-once delivery is impossible here.
     */
    @RabbitListener(queues = NotificationConfig.QUEUE)
    @Transactional
    public void onBookingEvent(BookingEvent event) {
        Long chatId = event.recipientChatId();
        if (chatId == null) {
            return;
        }
        if (!notificationRepository.addIfAbsent(event.eventId(), chatId)) {
            log.info("Event {} was already processed", event.eventId());
            return;
        }
        try {
            notificationSender.send(chatId, NotificationText.of(event));
        } catch (UndeliverableNotificationException ex) {
            log.warn("Notification for event {} cannot be delivered: {}", event.eventId(), ex.getMessage());
            notificationRepository.markUndeliverable(event.eventId());
        }
    }
}
