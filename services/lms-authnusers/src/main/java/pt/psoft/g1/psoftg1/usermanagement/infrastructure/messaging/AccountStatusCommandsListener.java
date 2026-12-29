package pt.psoft.g1.psoftg1.usermanagement.infrastructure.messaging;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import pt.psoft.g1.psoftg1.shared.messaging.IdempotentConsumer;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.MessageEnvelope;
import pt.psoft.g1.psoftg1.usermanagement.services.AccountDisablingService;
import pt.psoft.g1.psoftg1.usermanagement.services.AccountStatusMessages;
import pt.psoft.g1.psoftg1.usermanagement.services.DisableUserCommand;

@Component
@RequiredArgsConstructor
public class AccountStatusCommandsListener {

    public static final String QUEUE = "authnusers.account-status";

    private static final Logger LOG = LoggerFactory.getLogger(AccountStatusCommandsListener.class);

    private final IdempotentConsumer idempotentConsumer;

    private final MessageCodec codec;

    private final AccountDisablingService accountDisablingService;

    @RabbitListener(queues = QUEUE)
    public void onMessage(Message message) {
        idempotentConsumer.consume(message.getBody(), this::apply);
    }

    private void apply(MessageEnvelope envelope) {
        if (AccountStatusMessages.DISABLE_USER.equals(envelope.type())) {
            accountDisablingService.disable(
                    envelope.correlationId(), codec.payload(envelope, DisableUserCommand.class));
        } else {
            LOG.info("Message that is not DisableUser ignored");
        }
    }
}
