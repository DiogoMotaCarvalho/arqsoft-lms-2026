package pt.psoft.g1.psoftg1.sagamanagement.infrastructure.messaging;

import java.util.List;
import org.springframework.amqp.core.Declarables;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import pt.psoft.g1.psoftg1.sagamanagement.services.SagaReplies;
import pt.psoft.g1.psoftg1.shared.messaging.Exchanges;
import pt.psoft.g1.psoftg1.shared.messaging.MessagingConfig;

@Configuration
public class SagaMessagingConfig {

    @Bean
    public Declarables sagaRepliesQueue() {
        return MessagingConfig.consumerQueue(
                SagaReplies.QUEUE, Exchanges.COMMANDS, List.of(SagaReplies.ROUTING_KEY));
    }
}
