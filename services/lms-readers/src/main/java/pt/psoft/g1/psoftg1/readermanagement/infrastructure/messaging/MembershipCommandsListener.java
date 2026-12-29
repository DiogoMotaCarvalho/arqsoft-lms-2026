package pt.psoft.g1.psoftg1.readermanagement.infrastructure.messaging;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import pt.psoft.g1.psoftg1.readermanagement.services.MembershipCommand;
import pt.psoft.g1.psoftg1.readermanagement.services.MembershipMessages;
import pt.psoft.g1.psoftg1.readermanagement.services.MembershipService;
import pt.psoft.g1.psoftg1.shared.messaging.IdempotentConsumer;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.MessageEnvelope;

@Component
@RequiredArgsConstructor
public class MembershipCommandsListener {

    public static final String QUEUE = "readers.memberships";

    private static final Logger LOG = LoggerFactory.getLogger(MembershipCommandsListener.class);

    private final IdempotentConsumer idempotentConsumer;

    private final MessageCodec codec;

    private final MembershipService membershipService;

    @RabbitListener(queues = QUEUE)
    public void onMessage(Message message) {
        idempotentConsumer.consume(message.getBody(), this::apply);
    }

    private void apply(MessageEnvelope envelope) {
        switch (envelope.type()) {
            case MembershipMessages.CLOSE_MEMBERSHIP ->
                    membershipService.close(envelope.correlationId(), command(envelope));
            case MembershipMessages.REOPEN_MEMBERSHIP ->
                    membershipService.reopen(envelope.correlationId(), command(envelope));
            default -> LOG.info("Ignored message type {}", envelope.type());
        }
    }

    private MembershipCommand command(MessageEnvelope envelope) {
        return codec.payload(envelope, MembershipCommand.class);
    }
}
