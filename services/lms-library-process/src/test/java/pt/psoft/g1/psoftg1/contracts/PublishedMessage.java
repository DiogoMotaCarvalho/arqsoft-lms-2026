package pt.psoft.g1.psoftg1.contracts;

import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;

import au.com.dius.pact.provider.MessageAndMetadata;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.mockito.ArgumentCaptor;
import pt.psoft.g1.psoftg1.shared.messaging.OutboxMessage;
import pt.psoft.g1.psoftg1.shared.messaging.OutboxRepository;

final class PublishedMessage {

    private PublishedMessage() {}

    static MessageAndMetadata of(OutboxRepository outboxRepository, String type) {
        ArgumentCaptor<OutboxMessage> saved = ArgumentCaptor.forClass(OutboxMessage.class);
        verify(outboxRepository, atLeastOnce()).save(saved.capture());
        OutboxMessage message =
                saved.getAllValues().stream()
                        .filter(candidate -> candidate.getType().equals(type))
                        .findFirst()
                        .orElseThrow();
        return new MessageAndMetadata(
                message.getEnvelope().getBytes(StandardCharsets.UTF_8),
                Map.of(
                        "exchange", message.getExchange(),
                        "routingKey", message.getRoutingKey(),
                        "contentType", "application/json"));
    }
}
