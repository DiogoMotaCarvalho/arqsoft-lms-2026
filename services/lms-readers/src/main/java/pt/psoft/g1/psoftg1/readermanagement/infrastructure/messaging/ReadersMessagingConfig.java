package pt.psoft.g1.psoftg1.readermanagement.infrastructure.messaging;

import java.util.List;
import org.springframework.amqp.core.Declarables;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import pt.psoft.g1.psoftg1.readermanagement.services.GenreInterestMessages;
import pt.psoft.g1.psoftg1.readermanagement.services.MembershipMessages;
import pt.psoft.g1.psoftg1.readermanagement.services.ReaderBlockMessages;
import pt.psoft.g1.psoftg1.shared.messaging.Exchanges;
import pt.psoft.g1.psoftg1.shared.messaging.MessagingConfig;

@Configuration
public class ReadersMessagingConfig {

    @Bean
    public Declarables genreInterestCommandsQueue() {
        return MessagingConfig.consumerQueue(
                GenreInterestCommandsListener.QUEUE,
                Exchanges.COMMANDS,
                List.of(GenreInterestMessages.REPLACE_GENRE_INTEREST_KEY));
    }

    @Bean
    public Declarables readerBlockCommandsQueue() {
        return MessagingConfig.consumerQueue(
                ReaderBlockCommandsListener.QUEUE,
                Exchanges.COMMANDS,
                List.of(ReaderBlockMessages.BLOCK_READER_KEY));
    }

    @Bean
    public Declarables membershipCommandsQueue() {
        return MessagingConfig.consumerQueue(
                MembershipCommandsListener.QUEUE,
                Exchanges.COMMANDS,
                List.of(
                        MembershipMessages.CLOSE_MEMBERSHIP_KEY,
                        MembershipMessages.REOPEN_MEMBERSHIP_KEY));
    }
}
