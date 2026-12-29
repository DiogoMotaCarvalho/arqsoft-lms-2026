package pt.psoft.g1.psoftg1.lendingmanagement.infrastructure.messaging;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import pt.psoft.g1.psoftg1.lendingmanagement.services.LostLendingCommand;
import pt.psoft.g1.psoftg1.lendingmanagement.services.LostLendingMessages;
import pt.psoft.g1.psoftg1.lendingmanagement.services.LostLendingService;
import pt.psoft.g1.psoftg1.shared.messaging.IdempotentConsumer;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.MessageEnvelope;

@Component
@RequiredArgsConstructor
public class LostLendingCommandsListener {

    public static final String QUEUE = "lendings.losses";

    private static final Logger LOG = LoggerFactory.getLogger(LostLendingCommandsListener.class);

    private final IdempotentConsumer idempotentConsumer;

    private final MessageCodec codec;

    private final LostLendingService lostLendingService;

    @RabbitListener(queues = QUEUE)
    public void onMessage(Message message) {
        idempotentConsumer.consume(message.getBody(), this::apply);
    }

    private void apply(MessageEnvelope envelope) {
        LostLendingCommand command = codec.payload(envelope, LostLendingCommand.class);
        String sagaId = envelope.correlationId();
        switch (envelope.type()) {
            case LostLendingMessages.CLOSE_LENDING_AS_LOST ->
                    lostLendingService.closeAsLost(sagaId, command);
            case LostLendingMessages.REOPEN_LENDING -> lostLendingService.reopen(sagaId, command);
            default -> LOG.info("Ignored message type {}", envelope.type());
        }
    }
}
