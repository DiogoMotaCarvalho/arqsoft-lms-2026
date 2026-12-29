package pt.psoft.g1.psoftg1.notificationmanagement.infrastructure.messaging;

import java.time.Clock;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(name = "lms.messaging.enabled", havingValue = "true")
public class NotificationsMessagingConfig {

  private static final String EVENTS = "lms.events";

  private static final String DEAD_LETTERS = "lms.dead-letters";

  private static final String DEAD_LETTER_QUEUE = LendingEventsConsumer.QUEUE + ".dlq";

  @Bean
  public Declarables notificationsQueue() {
    Queue queue =
        QueueBuilder.durable(LendingEventsConsumer.QUEUE)
            .deadLetterExchange(DEAD_LETTERS)
            .deadLetterRoutingKey(LendingEventsConsumer.QUEUE)
            .build();
    return new Declarables(
        new TopicExchange(EVENTS, true, false),
        new DirectExchange(DEAD_LETTERS, true, false),
        queue,
        QueueBuilder.durable(DEAD_LETTER_QUEUE).build(),
        new Binding(
            LendingEventsConsumer.QUEUE,
            Binding.DestinationType.QUEUE,
            EVENTS,
            "lendings.lending.*",
            null),
        new Binding(
            DEAD_LETTER_QUEUE,
            Binding.DestinationType.QUEUE,
            DEAD_LETTERS,
            LendingEventsConsumer.QUEUE,
            null));
  }

  @Bean
  @ConditionalOnMissingBean
  public Clock messagingClock() {
    return Clock.systemUTC();
  }
}
