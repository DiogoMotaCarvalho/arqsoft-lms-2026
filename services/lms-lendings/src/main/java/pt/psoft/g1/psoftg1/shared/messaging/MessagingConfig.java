package pt.psoft.g1.psoftg1.shared.messaging;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
public class MessagingConfig {

    public static final String DEAD_LETTER_SUFFIX = ".dlq";

    public static Declarables consumerQueue(
            String name, String exchange, List<String> routingKeys) {
        Queue queue =
                QueueBuilder.durable(name)
                        .deadLetterExchange(Exchanges.DEAD_LETTERS)
                        .deadLetterRoutingKey(name)
                        .build();
        Queue deadLetters = QueueBuilder.durable(name + DEAD_LETTER_SUFFIX).build();
        List<Declarable> declarables = new ArrayList<>();
        declarables.add(queue);
        declarables.add(deadLetters);
        declarables.add(binding(deadLetters.getName(), Exchanges.DEAD_LETTERS, name));
        routingKeys.forEach(key -> declarables.add(binding(name, exchange, key)));
        return new Declarables(declarables);
    }

    private static Binding binding(String queue, String exchange, String routingKey) {
        return new Binding(queue, Binding.DestinationType.QUEUE, exchange, routingKey, null);
    }

    @Bean
    public Clock messagingClock() {
        return Clock.systemUTC();
    }

    @Bean
    public TopicExchange eventsExchange() {
        return new TopicExchange(Exchanges.EVENTS, true, false);
    }

    @Bean
    public DirectExchange commandsExchange() {
        return new DirectExchange(Exchanges.COMMANDS, true, false);
    }

    @Bean
    public DirectExchange deadLettersExchange() {
        return new DirectExchange(Exchanges.DEAD_LETTERS, true, false);
    }
}
