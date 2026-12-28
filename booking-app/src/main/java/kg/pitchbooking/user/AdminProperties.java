package kg.pitchbooking.user;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.StringUtils;

@ConfigurationProperties("app.admin")
public record AdminProperties(String email, String password) {

    boolean isConfigured() {
        return StringUtils.hasText(email) && StringUtils.hasText(password);
    }
}
