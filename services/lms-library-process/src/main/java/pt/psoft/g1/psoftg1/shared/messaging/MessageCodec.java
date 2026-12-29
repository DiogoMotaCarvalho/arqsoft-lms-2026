package pt.psoft.g1.psoftg1.shared.messaging;

import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
public class MessageCodec {

    private final ObjectMapper objectMapper;

    public MessageEnvelope envelope(
            String type, String correlationId, Object payload, Instant occurredAt) {
        String messageId = UUID.randomUUID().toString();
        String correlation = correlationId != null ? correlationId : messageId;
        return new MessageEnvelope(
                messageId,
                correlation,
                type,
                MessageEnvelope.CURRENT_VERSION,
                occurredAt,
                objectMapper.valueToTree(payload));
    }

    public String write(MessageEnvelope envelope) {
        return objectMapper.writeValueAsString(envelope);
    }

    public MessageEnvelope read(byte[] body) {
        try {
            MessageEnvelope envelope = objectMapper.readValue(body, MessageEnvelope.class);
            if (envelope.messageId() != null && envelope.type() != null) {
                return envelope;
            } else {
                throw new MalformedMessageException("Message without messageId or type");
            }
        } catch (JacksonException e) {
            throw new MalformedMessageException("Message is not a valid envelope", e);
        }
    }

    public <T> T payload(MessageEnvelope envelope, Class<T> type) {
        return objectMapper.treeToValue(envelope.payload(), type);
    }
}
