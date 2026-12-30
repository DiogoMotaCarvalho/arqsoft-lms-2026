package pt.psoft.g1.psoftg1.reportmanagement.infrastructure.messaging;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import pt.psoft.g1.psoftg1.lendingmanagement.infrastructure.messaging.CopyPayload;
import pt.psoft.g1.psoftg1.lendingmanagement.infrastructure.messaging.LendingPayload;
import pt.psoft.g1.psoftg1.reportmanagement.services.BookPayload;
import pt.psoft.g1.psoftg1.reportmanagement.services.GenreMergedPayload;
import pt.psoft.g1.psoftg1.reportmanagement.services.ReportProjection;
import pt.psoft.g1.psoftg1.shared.messaging.IdempotentConsumer;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.MessageEnvelope;

@Component
@RequiredArgsConstructor
public class ReportEventsListener {

    public static final String QUEUE = "lendings.reports";

    private static final Logger LOG = LoggerFactory.getLogger(ReportEventsListener.class);

    private final IdempotentConsumer idempotentConsumer;

    private final MessageCodec codec;

    private final ReportProjection projection;

    @RabbitListener(queues = QUEUE)
    public void onMessage(Message message) {
        idempotentConsumer.consume(QUEUE, message.getBody(), this::apply);
    }

    private void apply(MessageEnvelope envelope) {
        switch (envelope.type()) {
            case "LendingCreated", "LendingRenewed", "LendingReturned", "LendingOverdue" ->
                    projection.applyLending(
                            codec.payload(envelope, LendingPayload.class), envelope.occurredAt());
            case "CopyCreated", "CopyStatusChanged" ->
                    projection.applyCopy(codec.payload(envelope, CopyPayload.class));
            case "BookCreated", "BookUpdated" ->
                    projection.applyBook(codec.payload(envelope, BookPayload.class));
            case "GenreMerged" ->
                    projection.applyGenreMerge(codec.payload(envelope, GenreMergedPayload.class));
            default -> LOG.info("Ignored message type {}", envelope.type());
        }
    }
}
