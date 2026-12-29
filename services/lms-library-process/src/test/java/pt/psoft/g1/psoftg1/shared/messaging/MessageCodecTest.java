package pt.psoft.g1.psoftg1.shared.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class MessageCodecTest {

    private static final Instant NOW = Instant.parse("2026-12-29T10:15:30Z");

    private final MessageCodec codec = new MessageCodec(JsonMapper.builder().build());

    @Test
    void ensureEventEnvelopeUsesItsMessageIdAsCorrelationId() {
        MessageEnvelope envelope =
                codec.envelope("CopyCreated", null, Map.of("copyId", "9789720706386-1"), NOW);

        assertThat(envelope.messageId()).isNotBlank();
        assertThat(envelope.correlationId()).isEqualTo(envelope.messageId());
        assertThat(envelope.type()).isEqualTo("CopyCreated");
        assertThat(envelope.version()).isEqualTo(MessageEnvelope.CURRENT_VERSION);
        assertThat(envelope.occurredAt()).isEqualTo(NOW);
        assertThat(envelope.payload().get("copyId").asString()).isEqualTo("9789720706386-1");
    }

    @Test
    void ensureCommandEnvelopeKeepsTheGivenCorrelationId() {
        MessageEnvelope envelope = codec.envelope("CreateReaderAccount", "saga-1", Map.of(), NOW);

        assertThat(envelope.correlationId()).isEqualTo("saga-1");
    }

    @Test
    void ensureEnvelopeSurvivesARoundTripThroughJson() {
        MessageEnvelope envelope =
                codec.envelope("LendingCreated", null, Map.of("lendingNumber", "2026/1"), NOW);

        MessageEnvelope read = codec.read(codec.write(envelope).getBytes(StandardCharsets.UTF_8));

        assertThat(read).isEqualTo(envelope);
    }

    @Test
    void ensurePayloadIsMappedToTheRequestedType() {
        MessageEnvelope envelope =
                codec.envelope("CopyCreated", null, Map.of("copyId", "c-1", "isbn", "i-1"), NOW);

        Sample sample = codec.payload(envelope, Sample.class);

        assertThat(sample).isEqualTo(new Sample("c-1", "i-1"));
    }

    @Test
    void ensureMalformedMessageIsRejected() {
        byte[] body = "not json".getBytes(StandardCharsets.UTF_8);

        assertThrows(MalformedMessageException.class, () -> codec.read(body));
    }

    @Test
    void ensureMessageWithoutIdIsRejected() {
        byte[] body = "{\"type\":\"CopyCreated\"}".getBytes(StandardCharsets.UTF_8);

        assertThrows(MalformedMessageException.class, () -> codec.read(body));
    }

    record Sample(String copyId, String isbn) {}
}
