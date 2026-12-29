package pt.psoft.g1.psoftg1.lendingmanagement.infrastructure.messaging;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import pt.psoft.g1.psoftg1.lendingmanagement.services.LendingSuspensionCommand;
import pt.psoft.g1.psoftg1.lendingmanagement.services.LendingSuspensionMessages;
import pt.psoft.g1.psoftg1.lendingmanagement.services.LendingSuspensionService;
import pt.psoft.g1.psoftg1.shared.messaging.IdempotentConsumer;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.MessageEnvelope;

@Component
@RequiredArgsConstructor
public class LendingSuspensionCommandsListener {

    public static final String QUEUE = "lendings.suspensions";

    private static final Logger LOG =
            LoggerFactory.getLogger(LendingSuspensionCommandsListener.class);

    private final IdempotentConsumer idempotentConsumer;

    private final MessageCodec codec;

    private final LendingSuspensionService lendingSuspensionService;

    @RabbitListener(queues = QUEUE)
    public void onMessage(Message message) {
        idempotentConsumer.consume(message.getBody(), this::apply);
    }

    private void apply(MessageEnvelope envelope) {
        switch (envelope.type()) {
            case LendingSuspensionMessages.SUSPEND_LENDING ->
                    lendingSuspensionService.suspend(envelope.correlationId(), command(envelope));
            case LendingSuspensionMessages.RESUME_LENDING ->
                    lendingSuspensionService.resume(envelope.correlationId(), command(envelope));
            default -> LOG.info("Ignored message type {}", envelope.type());
        }
    }

    private LendingSuspensionCommand command(MessageEnvelope envelope) {
        return codec.payload(envelope, LendingSuspensionCommand.class);
    }
}
