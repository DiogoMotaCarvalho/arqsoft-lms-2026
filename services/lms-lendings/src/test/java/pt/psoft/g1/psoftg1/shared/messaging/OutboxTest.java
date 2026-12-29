package pt.psoft.g1.psoftg1.shared.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class OutboxTest {

    private static final Instant NOW = Instant.parse("2026-12-29T10:15:30Z");

    @Mock private OutboxRepository outboxRepository;

    @Spy private MessageCodec codec = new MessageCodec(JsonMapper.builder().build());

    @Spy private Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    @InjectMocks private Outbox outbox;

    @Captor private ArgumentCaptor<OutboxMessage> row;

    @Test
    void ensureEventIsWrittenToTheOutboxForTheEventsExchange() {
        MessageEnvelope envelope =
                outbox.publishEvent(
                        "lendings.lending.created",
                        "LendingCreated",
                        Map.of("lendingNumber", "2026/1"));

        verify(outboxRepository).save(row.capture());
        assertThat(row.getValue().getExchange()).isEqualTo(Exchanges.EVENTS);
        assertThat(row.getValue().getRoutingKey()).isEqualTo("lendings.lending.created");
        assertThat(row.getValue().getMessageId()).isEqualTo(envelope.messageId());
        assertThat(row.getValue().getCorrelationId()).isEqualTo(envelope.messageId());
        assertThat(row.getValue().getType()).isEqualTo("LendingCreated");
        assertThat(row.getValue().getCreatedAt()).isEqualTo(NOW);
        assertThat(row.getValue().getPublishedAt()).isNull();
        assertThat(codec.read(row.getValue().getEnvelope().getBytes())).isEqualTo(envelope);
    }

    @Test
    void ensureCommandIsWrittenToTheOutboxForTheCommandsExchange() {
        outbox.sendCommand("users.account.create", "CreateReaderAccount", "saga-1", Map.of());

        verify(outboxRepository).save(row.capture());
        assertThat(row.getValue().getExchange()).isEqualTo(Exchanges.COMMANDS);
        assertThat(row.getValue().getCorrelationId()).isEqualTo("saga-1");
    }
}
