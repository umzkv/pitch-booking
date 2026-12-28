package kg.pitchbooking.notification;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.telegram")
public record TelegramProperties(String baseUrl, String botToken) {
}
