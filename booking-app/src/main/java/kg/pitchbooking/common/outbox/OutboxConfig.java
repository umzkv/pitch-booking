package kg.pitchbooking.common.outbox;

import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OutboxConfig {

    public static final String EXCHANGE = "booking.events";

    @Bean
    public TopicExchange bookingEventsExchange() {
        return new TopicExchange(EXCHANGE);
    }
}
