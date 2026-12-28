package kg.pitchbooking.notification;

public class UndeliverableNotificationException extends RuntimeException {

    public UndeliverableNotificationException(String message) {
        super(message);
    }
}
