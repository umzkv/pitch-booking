package kg.pitchbooking.notification;

import java.net.http.HttpClient;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

@Configuration
@EnableConfigurationProperties(TelegramProperties.class)
public class NotificationConfig {

    static final String EXCHANGE = "booking.events";
    static final String QUEUE = "notifications";
    static final String DEAD_LETTER_QUEUE = "notifications.dead";

    private static final Logger log = LoggerFactory.getLogger(NotificationConfig.class);
    private static final Duration TELEGRAM_TIMEOUT = Duration.ofSeconds(5);

    @Bean
    public TopicExchange bookingEventsExchange() {
        return new TopicExchange(EXCHANGE);
    }

    @Bean
    public Queue notificationQueue() {
        return QueueBuilder.durable(QUEUE)
                .deadLetterExchange("")
                .deadLetterRoutingKey(DEAD_LETTER_QUEUE)
                .build();
    }

    @Bean
    public Queue deadLetterQueue() {
        return QueueBuilder.durable(DEAD_LETTER_QUEUE).build();
    }

    @Bean
    public Binding notificationBinding(Queue notificationQueue, TopicExchange bookingEventsExchange) {
        return BindingBuilder.bind(notificationQueue).to(bookingEventsExchange).with("booking.*");
    }

    @Bean
    public JacksonJsonMessageConverter messageConverter(JsonMapper jsonMapper) {
        return new JacksonJsonMessageConverter(jsonMapper);
    }

    @Bean
    public NotificationSender notificationSender(TelegramProperties properties) {
        if (!StringUtils.hasText(properties.botToken())) {
            log.warn("TELEGRAM_BOT_TOKEN is not set, notifications will only be logged");
            return new LoggingNotificationSender();
        }
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(TELEGRAM_TIMEOUT).build());
        requestFactory.setReadTimeout(TELEGRAM_TIMEOUT);
        RestClient restClient = RestClient.builder()
                .baseUrl(properties.baseUrl())
                .requestFactory(requestFactory)
                .build();
        return new TelegramNotificationSender(restClient, properties.botToken());
    }
}
