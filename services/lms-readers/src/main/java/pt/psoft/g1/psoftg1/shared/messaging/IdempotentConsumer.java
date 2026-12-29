package pt.psoft.g1.psoftg1.shared.messaging;

import java.time.Clock;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class IdempotentConsumer {

    private final ProcessedMessageRepository processedMessageRepository;

    private final MessageCodec codec;

    private final Clock clock;

    @Transactional
    public boolean consume(byte[] body, Consumer<MessageEnvelope> handler) {
        MessageEnvelope envelope = codec.read(body);
        boolean firstDelivery = !processedMessageRepository.existsById(envelope.messageId());
        if (firstDelivery) {
            handler.accept(envelope);
            processedMessageRepository.save(
                    new ProcessedMessage(envelope.messageId(), envelope.type(), clock.instant()));
        }
        return firstDelivery;
    }
}
