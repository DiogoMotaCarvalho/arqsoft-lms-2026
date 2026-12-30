package pt.psoft.g1.psoftg1.reportmanagement.infrastructure.messaging;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.core.MessageBuilder;
import pt.psoft.g1.psoftg1.lendingmanagement.infrastructure.messaging.CopyPayload;
import pt.psoft.g1.psoftg1.lendingmanagement.infrastructure.messaging.LendingPayload;
import pt.psoft.g1.psoftg1.reportmanagement.services.BookPayload;
import pt.psoft.g1.psoftg1.reportmanagement.services.GenreMergedPayload;
import pt.psoft.g1.psoftg1.reportmanagement.services.ReportProjection;
import pt.psoft.g1.psoftg1.shared.messaging.IdempotentConsumer;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.MessageEnvelope;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class ReportEventsListenerTest {

    private static final Instant OCCURRED_AT = Instant.parse("2026-12-29T10:00:00Z");

    @Mock private IdempotentConsumer idempotentConsumer;

    @Mock private ReportProjection projection;

    @Spy private MessageCodec codec = new MessageCodec(JsonMapper.builder().build());

    @InjectMocks private ReportEventsListener listener;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void applyEveryMessageOnce() {
        when(idempotentConsumer.consume(eq(ReportEventsListener.QUEUE), any(), any()))
                .thenAnswer(
                        call -> {
                            MessageEnvelope envelope = codec.read(call.getArgument(1));
                            ((Consumer<MessageEnvelope>) call.getArgument(2)).accept(envelope);
                            return true;
                        });
    }

    @Test
    void ensureLendingEventIsProjectedWithItsEventTime() {
        LendingPayload lending =
                new LendingPayload(
                        "2026/1",
                        "9789720706386-1",
                        "9789720706386",
                        "2026/1",
                        null,
                        null,
                        LocalDate.of(2026, 12, 29),
                        LocalDate.of(2027, 1, 13),
                        null);

        deliver("LendingCreated", lending);

        verify(projection).applyLending(lending, OCCURRED_AT);
    }

    @Test
    void ensureCopyEventIsProjected() {
        CopyPayload copy = new CopyPayload("9789720706386-1", "9789720706386", "T", "LENT", 1L);

        deliver("CopyStatusChanged", copy);

        verify(projection).applyCopy(copy);
    }

    @Test
    void ensureBookEventIsProjected() {
        BookPayload book = new BookPayload("9789720706386", "T", "Infantil", List.of("A"), "D", 0L);

        deliver("BookUpdated", book);

        verify(projection).applyBook(book);
    }

    @Test
    void ensureGenreMergedEventIsProjected() {
        GenreMergedPayload merge = new GenreMergedPayload("Infantil", "Juvenil");

        deliver("GenreMerged", merge);

        verify(projection).applyGenreMerge(merge);
    }

    @Test
    void ensureUnknownEventIsIgnored() {
        deliver("ReaderUpdated", new GenreMergedPayload("a", "b"));

        verifyNoInteractions(projection);
    }

    private void deliver(String type, Object payload) {
        MessageEnvelope envelope = codec.envelope(type, null, payload, OCCURRED_AT);
        listener.onMessage(
                MessageBuilder.withBody(codec.write(envelope).getBytes(StandardCharsets.UTF_8))
                        .build());
    }
}
