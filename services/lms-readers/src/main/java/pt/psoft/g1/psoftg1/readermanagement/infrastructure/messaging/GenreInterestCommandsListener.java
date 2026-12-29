package pt.psoft.g1.psoftg1.readermanagement.infrastructure.messaging;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import pt.psoft.g1.psoftg1.readermanagement.services.GenreInterestCommand;
import pt.psoft.g1.psoftg1.readermanagement.services.GenreInterestMessages;
import pt.psoft.g1.psoftg1.readermanagement.services.GenreInterestService;
import pt.psoft.g1.psoftg1.shared.messaging.IdempotentConsumer;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.MessageEnvelope;

@Component
@RequiredArgsConstructor
public class GenreInterestCommandsListener {

    public static final String QUEUE = "readers.interests";

    private static final Logger LOG = LoggerFactory.getLogger(GenreInterestCommandsListener.class);

    private final IdempotentConsumer idempotentConsumer;

    private final MessageCodec codec;

    private final GenreInterestService genreInterestService;

    @RabbitListener(queues = QUEUE)
    public void onMessage(Message message) {
        idempotentConsumer.consume(message.getBody(), this::apply);
    }

    private void apply(MessageEnvelope envelope) {
        switch (envelope.type()) {
            case GenreInterestMessages.REPLACE_GENRE_INTEREST ->
                    genreInterestService.replaceGenre(
                            envelope.correlationId(),
                            codec.payload(envelope, GenreInterestCommand.class));
            default -> LOG.info("Ignored message type {}", envelope.type());
        }
    }
}
