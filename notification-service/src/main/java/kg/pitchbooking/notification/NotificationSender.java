package kg.pitchbooking.notification;

public interface NotificationSender {

    /**
     * @throws UndeliverableNotificationException if this message can never be delivered
     * @throws NotificationSendingException if another attempt may succeed
     */
    void send(long chatId, String text);
}
