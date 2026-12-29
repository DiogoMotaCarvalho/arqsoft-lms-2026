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
import pt.psoft.g1.psoftg1.usermanagement.services.UserService;

@Component
@RequiredArgsConstructor
public class AccountCommandsListener {

    public static final String QUEUE = "authnusers.accounts";

    public static final String CREATE_READER_ACCOUNT = "users.account.create";

    private static final Logger LOG = LoggerFactory.getLogger(AccountCommandsListener.class);

    private final IdempotentConsumer idempotentConsumer;

    private final MessageCodec codec;

    private final UserService userService;

    @RabbitListener(queues = QUEUE)
    public void onMessage(Message message) {
        idempotentConsumer.consume(message.getBody(), this::apply);
    }

    private void apply(MessageEnvelope envelope) {
        AccountPayload account = codec.payload(envelope, AccountPayload.class);
        if (userService.usernameExists(account.username())) {
            LOG.info("Account already exists, command ignored");
        } else {
            userService.createReaderAccount(account.username(), account.password(), account.name());
        }
    }
}
