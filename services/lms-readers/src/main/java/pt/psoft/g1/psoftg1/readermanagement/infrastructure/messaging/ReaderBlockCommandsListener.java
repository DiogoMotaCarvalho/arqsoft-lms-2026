package pt.psoft.g1.psoftg1.readermanagement.infrastructure.messaging;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import pt.psoft.g1.psoftg1.readermanagement.services.ReaderBlockCommand;
import pt.psoft.g1.psoftg1.readermanagement.services.ReaderBlockMessages;
import pt.psoft.g1.psoftg1.readermanagement.services.ReaderBlockService;
import pt.psoft.g1.psoftg1.shared.messaging.IdempotentConsumer;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.MessageEnvelope;

@Component
@RequiredArgsConstructor
public class ReaderBlockCommandsListener {

    public static final String QUEUE = "readers.blocks";

    private static final Logger LOG = LoggerFactory.getLogger(ReaderBlockCommandsListener.class);

    private final IdempotentConsumer idempotentConsumer;

    private final MessageCodec codec;

    private final ReaderBlockService readerBlockService;

    @RabbitListener(queues = QUEUE)
    public void onMessage(Message message) {
        idempotentConsumer.consume(message.getBody(), this::apply);
    }

    private void apply(MessageEnvelope envelope) {
        switch (envelope.type()) {
            case ReaderBlockMessages.BLOCK_READER ->
                    readerBlockService.block(
                            envelope.correlationId(),
                            codec.payload(envelope, ReaderBlockCommand.class));
            default -> LOG.info("Ignored message type {}", envelope.type());
        }
    }
}
