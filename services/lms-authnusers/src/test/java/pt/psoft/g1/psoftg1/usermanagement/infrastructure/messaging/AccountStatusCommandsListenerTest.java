package pt.psoft.g1.psoftg1.usermanagement.infrastructure.messaging;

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
import pt.psoft.g1.psoftg1.shared.messaging.IdempotentConsumer;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.ProcessedMessageRepository;
import pt.psoft.g1.psoftg1.usermanagement.services.AccountDisablingService;
import pt.psoft.g1.psoftg1.usermanagement.services.DisableUserCommand;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class AccountStatusCommandsListenerTest {

    private static final Instant NOW = Instant.parse("2026-12-29T10:15:30Z");

    private static final DisableUserCommand COMMAND = new DisableUserCommand("manuel@gmail.com");

    @Mock private AccountDisablingService accountDisablingService;

    @Mock private ProcessedMessageRepository processedMessageRepository;

    @Spy private MessageCodec codec = new MessageCodec(JsonMapper.builder().build());

    @Spy private Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    @InjectMocks private IdempotentConsumer idempotentConsumer;

    private AccountStatusCommandsListener listener() {
        return new AccountStatusCommandsListener(
                idempotentConsumer, codec, accountDisablingService);
    }

    @Test
    void ensureDisableUserDisablesWithTheSagaId() {
        listener().onMessage(message("DisableUser"));

        verify(accountDisablingService).disable("saga-1", COMMAND);
    }

    @Test
    void ensureOtherCommandsAreIgnored() {
        listener().onMessage(message("CreateReaderAccount"));

        verifyNoInteractions(accountDisablingService);
    }

    private Message message(String type) {
        String body = codec.write(codec.envelope(type, "saga-1", COMMAND, NOW));
        return new Message(body.getBytes(StandardCharsets.UTF_8), new MessageProperties());
    }
}
