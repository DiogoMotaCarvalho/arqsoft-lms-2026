package pt.psoft.g1.psoftg1.lendingmanagement.infrastructure.messaging;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import pt.psoft.g1.psoftg1.shared.messaging.IdempotentConsumer;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.MessageEnvelope;

@Component
@RequiredArgsConstructor
public class ReplicaEventsListener {

    public static final String QUEUE = "lendings.replicas";

    private static final Logger LOG = LoggerFactory.getLogger(ReplicaEventsListener.class);

    private final IdempotentConsumer idempotentConsumer;

    private final MessageCodec codec;

    private final ReplicaUpdater replicaUpdater;

    @RabbitListener(queues = QUEUE)
    public void onMessage(Message message) {
        idempotentConsumer.consume(message.getBody(), this::apply);
    }

    private void apply(MessageEnvelope envelope) {
        switch (envelope.type()) {
            case "CopyCreated", "CopyStatusChanged" ->
                    replicaUpdater.applyCopy(codec.payload(envelope, CopyPayload.class));
            case "ReaderRegistered", "ReaderUpdated", "ReaderStatusChanged" ->
                    replicaUpdater.applyReader(codec.payload(envelope, ReaderPayload.class));
            default -> LOG.info("Ignored message type {}", envelope.type());
        }
    }
}
