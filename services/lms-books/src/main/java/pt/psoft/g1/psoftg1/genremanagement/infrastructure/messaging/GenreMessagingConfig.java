package pt.psoft.g1.psoftg1.genremanagement.infrastructure.messaging;

import java.util.List;
import org.springframework.amqp.core.Declarables;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import pt.psoft.g1.psoftg1.shared.messaging.Exchanges;
import pt.psoft.g1.psoftg1.shared.messaging.MessagingConfig;

@Configuration
public class GenreMessagingConfig {

    @Bean
    public Declarables genreCommandsQueue() {
        return MessagingConfig.consumerQueue(
                GenreCommandsListener.QUEUE,
                Exchanges.COMMANDS,
                List.of(
                        "books.genre.consolidate",
                        "books.genre.finalize-merge",
                        "books.genre.revert-consolidation"));
    }
}
