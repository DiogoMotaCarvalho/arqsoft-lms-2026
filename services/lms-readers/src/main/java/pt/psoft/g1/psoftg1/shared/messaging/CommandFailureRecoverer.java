package pt.psoft.g1.psoftg1.shared.messaging;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.ImmediateRequeueAmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.retry.MessageRecoverer;
import org.springframework.amqp.rabbit.retry.RejectAndDontRequeueRecoverer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class CommandFailureRecoverer implements MessageRecoverer {

    public static final String COMMAND_FAILED = "CommandFailed";

    public static final String REPLIES_KEY = "process.replies";

    private static final Logger LOG = LoggerFactory.getLogger(CommandFailureRecoverer.class);

    private final RabbitTemplate rabbitTemplate;

    private final MessageCodec codec;

    private final Clock clock;

    private final RejectAndDontRequeueRecoverer deadLetters = new RejectAndDontRequeueRecoverer();

    @Value("${lms.messaging.outbox.confirm-timeout-ms:5000}")
    private long confirmTimeoutMs;

    @Override
    public void recover(Message message, Throwable cause) {
        if (interrupted(cause)) {
            throw new ImmediateRequeueAmqpException("Command interrupted by a shutdown", cause);
        } else {
            reject(message, cause);
        }
    }

    private static boolean interrupted(Throwable cause) {
        boolean interrupted = false;
        Throwable current = cause;
        while (current != null && !interrupted) {
            interrupted = current instanceof InterruptedException;
            current = current.getCause();
        }
        return interrupted;
    }

    private void reject(Message message, Throwable cause) {
        if (Exchanges.COMMANDS.equals(message.getMessageProperties().getReceivedExchange())) {
            replyFailure(message, cause);
        } else {
            LOG.warn("Event failed 3 times and goes to the dead-letter queue");
        }
        deadLetters.recover(message, cause);
    }

    private void replyFailure(Message message, Throwable cause) {
        try {
            MessageEnvelope command = codec.read(message.getBody());
            MessageEnvelope reply =
                    codec.envelope(
                            COMMAND_FAILED,
                            command.correlationId(),
                            new CommandFailurePayload(command.type(), reasonOf(cause)),
                            clock.instant());
            send(reply);
        } catch (MalformedMessageException | AmqpException e) {
            LOG.error("Failure reply for a failed command could not be sent", e);
        }
    }

    private static String reasonOf(Throwable cause) {
        return NestedExceptionUtils.getMostSpecificCause(cause).toString();
    }

    private void send(MessageEnvelope reply) {
        Message amqp =
                MessageBuilder.withBody(codec.write(reply).getBytes(StandardCharsets.UTF_8))
                        .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                        .setContentEncoding(StandardCharsets.UTF_8.name())
                        .setMessageId(reply.messageId())
                        .setCorrelationId(reply.correlationId())
                        .setType(reply.type())
                        .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                        .build();
        rabbitTemplate.invoke(
                operations -> {
                    operations.send(Exchanges.COMMANDS, REPLIES_KEY, amqp);
                    operations.waitForConfirmsOrDie(confirmTimeoutMs);
                    return amqp;
                });
    }
}
