package pt.psoft.g1.psoftg1.lendingmanagement.infrastructure.messaging;

import java.util.List;
import org.springframework.amqp.core.Declarables;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import pt.psoft.g1.psoftg1.lendingmanagement.services.LendingSuspensionMessages;
import pt.psoft.g1.psoftg1.lendingmanagement.services.LostLendingMessages;
import pt.psoft.g1.psoftg1.reportmanagement.infrastructure.messaging.ReportEventsListener;
import pt.psoft.g1.psoftg1.shared.messaging.Exchanges;
import pt.psoft.g1.psoftg1.shared.messaging.MessagingConfig;

@Configuration
public class LendingsMessagingConfig {

    @Bean
    public Declarables replicaEventsQueue() {
        return MessagingConfig.consumerQueue(
                ReplicaEventsListener.QUEUE,
                Exchanges.EVENTS,
                List.of("books.copy.*", "readers.reader.*"));
    }

    @Bean
    public Declarables lostLendingCommandsQueue() {
        return MessagingConfig.consumerQueue(
                LostLendingCommandsListener.QUEUE,
                Exchanges.COMMANDS,
                List.of(
                        LostLendingMessages.CLOSE_LENDING_AS_LOST_KEY,
                        LostLendingMessages.REOPEN_LENDING_KEY));
    }

    @Bean
    public Declarables reportEventsQueue() {
        return MessagingConfig.consumerQueue(
                ReportEventsListener.QUEUE,
                Exchanges.EVENTS,
                List.of("lendings.lending.*", "books.copy.*", "books.book.*", "books.genre.*"));
    }

    @Bean
    public Declarables lendingSuspensionCommandsQueue() {
        return MessagingConfig.consumerQueue(
                LendingSuspensionCommandsListener.QUEUE,
                Exchanges.COMMANDS,
                List.of(
                        LendingSuspensionMessages.SUSPEND_LENDING_KEY,
                        LendingSuspensionMessages.RESUME_LENDING_KEY));
    }
}
