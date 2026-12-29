package pt.psoft.g1.psoftg1.bookmanagement.infrastructure.messaging;

import java.util.List;
import org.springframework.amqp.core.Declarables;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import pt.psoft.g1.psoftg1.bookmanagement.services.CopyLossMessages;
import pt.psoft.g1.psoftg1.shared.messaging.Exchanges;
import pt.psoft.g1.psoftg1.shared.messaging.MessagingConfig;

@Configuration
public class BooksMessagingConfig {

    @Bean
    public Declarables lendingEventsQueue() {
        return MessagingConfig.consumerQueue(
                LendingEventsListener.QUEUE,
                Exchanges.EVENTS,
                List.of("lendings.lending.created", "lendings.lending.returned"));
    }

    @Bean
    public Declarables copyLossCommandsQueue() {
        return MessagingConfig.consumerQueue(
                CopyLossCommandsListener.QUEUE,
                Exchanges.COMMANDS,
                List.of(
                        CopyLossMessages.MARK_COPY_LOST_KEY,
                        CopyLossMessages.RESTORE_LOST_COPY_KEY));
    }
}
