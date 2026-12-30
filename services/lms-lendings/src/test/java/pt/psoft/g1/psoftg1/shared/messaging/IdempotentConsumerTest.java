package pt.psoft.g1.psoftg1.shared.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class IdempotentConsumerTest {

    private static final Instant NOW = Instant.parse("2026-12-29T10:15:30Z");

    @Mock private ProcessedMessageRepository processedMessageRepository;

    @Spy private MessageCodec codec = new MessageCodec(JsonMapper.builder().build());

    @Spy private Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    @InjectMocks private IdempotentConsumer consumer;

    private final List<MessageEnvelope> handled = new ArrayList<>();

    @Test
    void ensureFirstDeliveryIsHandledAndRecorded() {
        MessageEnvelope envelope = codec.envelope("CopyCreated", null, Map.of(), NOW);
        when(processedMessageRepository.existsById(envelope.messageId())).thenReturn(false);

        boolean result = consumer.consume(bytes(envelope), handled::add);

        assertThat(result).isTrue();
        assertThat(handled).containsExactly(envelope);
        verify(processedMessageRepository).save(any(ProcessedMessage.class));
    }

    @Test
    void ensureRedeliveredMessageIsIgnored() {
        MessageEnvelope envelope = codec.envelope("CopyCreated", null, Map.of(), NOW);
        when(processedMessageRepository.existsById(envelope.messageId())).thenReturn(true);

        boolean result = consumer.consume(bytes(envelope), handled::add);

        assertThat(result).isFalse();
        assertThat(handled).isEmpty();
        verify(processedMessageRepository, never()).save(any(ProcessedMessage.class));
    }

    @Test
    void ensureMessageRecordedByAnotherConsumerIsHandledByANamedConsumer() {
        MessageEnvelope envelope = codec.envelope("CopyStatusChanged", null, Map.of(), NOW);
        when(processedMessageRepository.existsById("lendings.reports:" + envelope.messageId()))
                .thenReturn(false);

        boolean result = consumer.consume("lendings.reports", bytes(envelope), handled::add);

        assertThat(result).isTrue();
        assertThat(handled).containsExactly(envelope);
        verify(processedMessageRepository)
                .save(
                        argThat(
                                processed ->
                                        processed
                                                .getMessageId()
                                                .equals(
                                                        "lendings.reports:"
                                                                + envelope.messageId())));
    }

    @Test
    void ensureMessageRedeliveredToANamedConsumerIsIgnored() {
        MessageEnvelope envelope = codec.envelope("CopyStatusChanged", null, Map.of(), NOW);
        when(processedMessageRepository.existsById("lendings.reports:" + envelope.messageId()))
                .thenReturn(true);

        boolean result = consumer.consume("lendings.reports", bytes(envelope), handled::add);

        assertThat(result).isFalse();
        assertThat(handled).isEmpty();
    }

    private byte[] bytes(MessageEnvelope envelope) {
        return codec.write(envelope).getBytes(StandardCharsets.UTF_8);
    }
}
