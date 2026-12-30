package pt.psoft.g1.psoftg1.bookmanagement.infrastructure.messaging;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import pt.psoft.g1.psoftg1.bookmanagement.services.BookCopyService;
import pt.psoft.g1.psoftg1.shared.messaging.IdempotentConsumer;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.MessageEnvelope;

@Component
@RequiredArgsConstructor
public class LendingEventsListener {

    public static final String QUEUE = "books.lendings";

    private static final Logger LOG = LoggerFactory.getLogger(LendingEventsListener.class);

    private final IdempotentConsumer idempotentConsumer;

    private final MessageCodec codec;

    private final BookCopyService bookCopyService;

    @RabbitListener(queues = QUEUE)
    public void onMessage(Message message) {
        idempotentConsumer.consume(message.getBody(), this::apply);
    }

    private void apply(MessageEnvelope envelope) {
        LendingPayload lending = codec.payload(envelope, LendingPayload.class);
        switch (envelope.type()) {
            case "LendingCreated" ->
                    bookCopyService.lend(lending.copyId(), lending.lendingNumber());
            case "LendingReturned" ->
                    bookCopyService.giveBack(lending.copyId(), lending.lendingNumber());
            default -> LOG.info("Ignored message type {}", envelope.type());
        }
    }
}
