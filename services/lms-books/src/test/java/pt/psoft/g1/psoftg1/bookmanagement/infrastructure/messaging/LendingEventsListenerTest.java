package pt.psoft.g1.psoftg1.bookmanagement.infrastructure.messaging;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import pt.psoft.g1.psoftg1.bookmanagement.services.BookCopyService;
import pt.psoft.g1.psoftg1.shared.messaging.IdempotentConsumer;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.ProcessedMessageRepository;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class LendingEventsListenerTest {

    private static final Instant NOW = Instant.parse("2026-12-29T10:15:30Z");

    private static final String COPY_ID = "9782826012092-1";

    @Mock private BookCopyService bookCopyService;

    @Mock private ProcessedMessageRepository processedMessageRepository;

    @Spy private MessageCodec codec = new MessageCodec(JsonMapper.builder().build());

    @Spy private Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    @InjectMocks private IdempotentConsumer idempotentConsumer;

    private LendingEventsListener listener() {
        return new LendingEventsListener(idempotentConsumer, codec, bookCopyService);
    }

    @Test
    void ensureCreatedLendingLendsTheCopy() {
        listener().onMessage(message("LendingCreated"));

        verify(bookCopyService).lend(COPY_ID, "2026/1");
    }

    @Test
    void ensureReturnedLendingGivesTheCopyBack() {
        listener().onMessage(message("LendingReturned"));

        verify(bookCopyService).giveBack(COPY_ID, "2026/1");
    }

    @Test
    void ensureOtherLendingEventsAreIgnored() {
        listener().onMessage(message("LendingRenewed"));

        verifyNoInteractions(bookCopyService);
    }

    private Message message(String type) {
        String body =
                codec.write(
                        codec.envelope(
                                type,
                                null,
                                Map.of("lendingNumber", "2026/1", "copyId", COPY_ID),
                                NOW));
        return new Message(body.getBytes(StandardCharsets.UTF_8), new MessageProperties());
    }
}
