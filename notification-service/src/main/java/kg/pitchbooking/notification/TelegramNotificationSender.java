package kg.pitchbooking.notification;

import java.util.Map;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

public class TelegramNotificationSender implements NotificationSender {

    private static final int BAD_REQUEST = 400;
    private static final int FORBIDDEN = 403;

    private final RestClient restClient;
    private final String botToken;

    public TelegramNotificationSender(RestClient restClient, String botToken) {
        this.restClient = restClient;
        this.botToken = botToken;
    }

    @Override
    public void send(long chatId, String text) {
        HttpStatusCode status = callSendMessage(chatId, text);
        if (status.is2xxSuccessful()) {
            return;
        }
        // The chat does not exist or the user has blocked the bot. Everything else, including 429, is temporary
        // or a configuration problem that affects all messages.
        if (status.value() == BAD_REQUEST || status.value() == FORBIDDEN) {
            throw new UndeliverableNotificationException("Telegram rejected the message with status " + status.value());
        }
        throw new NotificationSendingException("Telegram responded with status " + status.value());
    }

    private HttpStatusCode callSendMessage(long chatId, String text) {
        try {
            return restClient.post()
                    .uri("/bot{token}/sendMessage", botToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("chat_id", chatId, "text", text))
                    .exchange((request, response) -> response.getStatusCode());
        } catch (RestClientException ex) {
            // The original exception contains the request URL, and Telegram puts the bot token there.
            throw new NotificationSendingException("Telegram is unreachable: " + ex.getClass().getSimpleName());
        }
    }
}
