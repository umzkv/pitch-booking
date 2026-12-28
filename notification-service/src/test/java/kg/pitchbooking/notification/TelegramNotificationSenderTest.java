package kg.pitchbooking.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.client.RestClient;

class TelegramNotificationSenderTest {

    private static final String TOKEN = "123:secret-token";

    private TelegramStub telegram;
    private TelegramNotificationSender sender;

    @BeforeEach
    void startTelegram() throws IOException {
        telegram = new TelegramStub();
        sender = new TelegramNotificationSender(RestClient.create(telegram.baseUrl()), TOKEN);
    }

    @AfterEach
    void stopTelegram() {
        telegram.stop();
    }

    @Test
    void callsSendMessage() {
        sender.send(42, "Hello");

        assertThat(telegram.requests()).singleElement().satisfies(request -> {
            assertThat(request.path()).isEqualTo("/bot" + TOKEN + "/sendMessage");
            assertThat(request.body()).contains("\"chat_id\":42", "\"text\":\"Hello\"");
        });
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 403})
    void treatsRejectedChatAsPermanentFailure(int status) {
        telegram.failAlways(status);

        assertThatThrownBy(() -> sender.send(42, "Hello")).isInstanceOf(UndeliverableNotificationException.class);
    }

    @ParameterizedTest
    @ValueSource(ints = {401, 429, 500})
    void treatsOtherStatusesAsTemporaryFailure(int status) {
        telegram.failAlways(status);

        assertThatThrownBy(() -> sender.send(42, "Hello")).isInstanceOf(NotificationSendingException.class);
    }

    @Test
    void doesNotLeakTokenWhenTelegramIsUnreachable() {
        telegram.stop();

        assertThatThrownBy(() -> sender.send(42, "Hello"))
                .isInstanceOf(NotificationSendingException.class)
                .hasNoCause()
                .message().doesNotContain("secret-token");
    }
}
