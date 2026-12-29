package pt.psoft.g1.psoftg1.bookmanagement.infrastructure.messaging;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import pt.psoft.g1.psoftg1.bookmanagement.services.CopyLossCommand;
import pt.psoft.g1.psoftg1.bookmanagement.services.CopyLossMessages;
import pt.psoft.g1.psoftg1.bookmanagement.services.CopyLossService;
import pt.psoft.g1.psoftg1.shared.messaging.IdempotentConsumer;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.MessageEnvelope;

@Component
@RequiredArgsConstructor
public class CopyLossCommandsListener {

    public static final String QUEUE = "books.copy-losses";

    private static final Logger LOG = LoggerFactory.getLogger(CopyLossCommandsListener.class);

    private final IdempotentConsumer idempotentConsumer;

    private final MessageCodec codec;

    private final CopyLossService copyLossService;

    @RabbitListener(queues = QUEUE)
    public void onMessage(Message message) {
        idempotentConsumer.consume(message.getBody(), this::apply);
    }

    private void apply(MessageEnvelope envelope) {
        CopyLossCommand command = codec.payload(envelope, CopyLossCommand.class);
        String sagaId = envelope.correlationId();
        switch (envelope.type()) {
            case CopyLossMessages.MARK_COPY_LOST -> copyLossService.markLost(sagaId, command);
            case CopyLossMessages.RESTORE_LOST_COPY -> copyLossService.restoreLost(sagaId, command);
            default -> LOG.info("Ignored message type {}", envelope.type());
        }
    }
}
