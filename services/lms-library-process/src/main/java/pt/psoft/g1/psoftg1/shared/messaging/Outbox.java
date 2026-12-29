package pt.psoft.g1.psoftg1.shared.messaging;

import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class Outbox {

    private final OutboxRepository outboxRepository;

    private final MessageCodec codec;

    private final Clock clock;

    @Transactional(propagation = Propagation.MANDATORY)
    public MessageEnvelope publishEvent(String routingKey, String type, Object payload) {
        return append(Exchanges.EVENTS, routingKey, type, null, payload);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public MessageEnvelope sendCommand(
            String routingKey, String type, String correlationId, Object payload) {
        return append(Exchanges.COMMANDS, routingKey, type, correlationId, payload);
    }

    private MessageEnvelope append(
            String exchange, String routingKey, String type, String correlationId, Object payload) {
        MessageEnvelope envelope = codec.envelope(type, correlationId, payload, clock.instant());
        outboxRepository.save(
                new OutboxMessage(exchange, routingKey, envelope, codec.write(envelope)));
        return envelope;
    }
}
