package pt.psoft.g1.psoftg1.lendingmanagement.infrastructure.messaging;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import pt.psoft.g1.psoftg1.lendingmanagement.services.LendingSuspensionCommand;
import pt.psoft.g1.psoftg1.lendingmanagement.services.LendingSuspensionService;
import pt.psoft.g1.psoftg1.shared.messaging.IdempotentConsumer;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.ProcessedMessageRepository;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class LendingSuspensionCommandsListenerTest {

    private static final Instant NOW = Instant.parse("2026-12-29T10:15:30Z");

    private static final LendingSuspensionCommand COMMAND = new LendingSuspensionCommand("2026/1");

    @Mock private LendingSuspensionService lendingSuspensionService;

    @Mock private ProcessedMessageRepository processedMessageRepository;

    @Spy private MessageCodec codec = new MessageCodec(JsonMapper.builder().build());

    @Spy private Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    @InjectMocks private IdempotentConsumer idempotentConsumer;

    private LendingSuspensionCommandsListener listener() {
        return new LendingSuspensionCommandsListener(
                idempotentConsumer, codec, lendingSuspensionService);
    }

    @Test
    void ensureSuspendLendingSuspendsWithTheSagaId() {
        listener().onMessage(message("SuspendLending"));

        verify(lendingSuspensionService).suspend("saga-1", COMMAND);
    }

    @Test
    void ensureResumeLendingResumesWithTheSagaId() {
        listener().onMessage(message("ResumeLending"));

        verify(lendingSuspensionService).resume("saga-1", COMMAND);
    }

    @Test
    void ensureOtherCommandsAreIgnored() {
        listener().onMessage(message("CloseMembership"));

        verifyNoInteractions(lendingSuspensionService);
    }

    private Message message(String type) {
        String body = codec.write(codec.envelope(type, "saga-1", COMMAND, NOW));
        return new Message(body.getBytes(StandardCharsets.UTF_8), new MessageProperties());
    }
}
