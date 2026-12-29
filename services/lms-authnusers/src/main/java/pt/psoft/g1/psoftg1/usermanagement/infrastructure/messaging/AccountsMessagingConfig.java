package pt.psoft.g1.psoftg1.usermanagement.infrastructure.messaging;

import java.util.List;
import org.springframework.amqp.core.Declarables;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import pt.psoft.g1.psoftg1.shared.messaging.Exchanges;
import pt.psoft.g1.psoftg1.shared.messaging.MessagingConfig;
import pt.psoft.g1.psoftg1.usermanagement.services.AccountStatusMessages;

@Configuration
public class AccountsMessagingConfig {

    @Bean
    public Declarables accountCommandsQueue() {
        return MessagingConfig.consumerQueue(
                AccountCommandsListener.QUEUE,
                Exchanges.COMMANDS,
                List.of(AccountCommandsListener.CREATE_READER_ACCOUNT));
    }

    @Bean
    public Declarables accountStatusCommandsQueue() {
        return MessagingConfig.consumerQueue(
                AccountStatusCommandsListener.QUEUE,
                Exchanges.COMMANDS,
                List.of(AccountStatusMessages.DISABLE_USER_KEY));
    }
}
