package pt.psoft.g1.psoftg1.contracts;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import au.com.dius.pact.provider.MessageAndMetadata;
import au.com.dius.pact.provider.PactVerifyProvider;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;
import org.mockito.ArgumentCaptor;
import pt.psoft.g1.psoftg1.lendingmanagement.infrastructure.messaging.LendingEventsOutboxWriter;
import pt.psoft.g1.psoftg1.lendingmanagement.model.events.LendingEvent;
import pt.psoft.g1.psoftg1.lendingmanagement.model.events.LendingEventType;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.Outbox;
import pt.psoft.g1.psoftg1.shared.messaging.OutboxMessage;
import pt.psoft.g1.psoftg1.shared.messaging.OutboxRepository;
import tools.jackson.databind.json.JsonMapper;

public class LendingsMessages {

    static final String PACKAGE = "pt.psoft.g1.psoftg1.contracts";

    private static final LocalDate START = LocalDate.of(2026, 12, 1);

    private final OutboxRepository outboxRepository = mock(OutboxRepository.class);

    private final LendingEventsOutboxWriter writer =
            new LendingEventsOutboxWriter(
                    new Outbox(
                            outboxRepository,
                            new MessageCodec(JsonMapper.builder().build()),
                            Clock.fixed(Instant.parse("2026-12-29T10:15:30Z"), ZoneOffset.UTC)));

    @PactVerifyProvider("a LendingCreated event")
    public MessageAndMetadata lendingCreated() {
        writer.on(event(LendingEventType.CREATED, null));
        return publishedMessage();
    }

    @PactVerifyProvider("a LendingReturned event")
    public MessageAndMetadata lendingReturned() {
        writer.on(event(LendingEventType.RETURNED, START.plusDays(10)));
        return publishedMessage();
    }

    private static LendingEvent event(LendingEventType type, LocalDate returnedDate) {
        return new LendingEvent(
                type,
                "2026/1",
                "manuel@gmail.com",
                "919191919",
                "2026/5",
                "9782826012092-1",
                "9782826012092",
                START,
                START.plusDays(15),
                returnedDate);
    }

    private MessageAndMetadata publishedMessage() {
        ArgumentCaptor<OutboxMessage> saved = ArgumentCaptor.forClass(OutboxMessage.class);
        verify(outboxRepository).save(saved.capture());
        OutboxMessage message = saved.getValue();
        return new MessageAndMetadata(
                message.getEnvelope().getBytes(StandardCharsets.UTF_8),
                Map.of(
                        "exchange", message.getExchange(),
                        "routingKey", message.getRoutingKey(),
                        "contentType", "application/json"));
    }
}
