package pt.psoft.g1.psoftg1.genremanagement.infrastructure.messaging;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import pt.psoft.g1.psoftg1.genremanagement.services.GenreCommand;
import pt.psoft.g1.psoftg1.genremanagement.services.GenreConsolidationService;
import pt.psoft.g1.psoftg1.genremanagement.services.GenreMessages;
import pt.psoft.g1.psoftg1.shared.messaging.IdempotentConsumer;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.MessageEnvelope;

@Component
@RequiredArgsConstructor
public class GenreCommandsListener {

    public static final String QUEUE = "books.genres";

    private static final Logger LOG = LoggerFactory.getLogger(GenreCommandsListener.class);

    private final IdempotentConsumer idempotentConsumer;

    private final MessageCodec codec;

    private final GenreConsolidationService consolidationService;

    @RabbitListener(queues = QUEUE)
    public void onMessage(Message message) {
        idempotentConsumer.consume(message.getBody(), this::apply);
    }

    private void apply(MessageEnvelope envelope) {
        GenreCommand command = codec.payload(envelope, GenreCommand.class);
        String sagaId = envelope.correlationId();
        switch (envelope.type()) {
            case GenreMessages.CONSOLIDATE_GENRE ->
                    consolidationService.consolidate(sagaId, command);
            case GenreMessages.FINALIZE_GENRE_MERGE ->
                    consolidationService.finalizeMerge(sagaId, command);
            case GenreMessages.REVERT_GENRE_CONSOLIDATION ->
                    consolidationService.revert(sagaId, command);
            default -> LOG.info("Ignored message type {}", envelope.type());
        }
    }
}
