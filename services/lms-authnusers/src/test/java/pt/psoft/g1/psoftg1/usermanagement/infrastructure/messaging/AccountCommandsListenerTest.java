package pt.psoft.g1.psoftg1.usermanagement.infrastructure.messaging;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import pt.psoft.g1.psoftg1.shared.messaging.IdempotentConsumer;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.ProcessedMessageRepository;
import pt.psoft.g1.psoftg1.usermanagement.services.UserService;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class AccountCommandsListenerTest {

    private static final Instant NOW = Instant.parse("2026-12-29T10:15:30Z");

    @Mock private UserService userService;

    @Mock private ProcessedMessageRepository processedMessageRepository;

    @Spy private MessageCodec codec = new MessageCodec(JsonMapper.builder().build());

    @Spy private Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    @InjectMocks private IdempotentConsumer idempotentConsumer;

    @Test
    void ensureCommandCreatesAReaderAccount() {
        when(userService.usernameExists("joana@gmail.com")).thenReturn(false);

        listener().onMessage(command());

        verify(userService).createReaderAccount("joana@gmail.com", "Joaninha123!", "Joana Silva");
    }

    @Test
    void ensureExistingAccountIsLeftUnchanged() {
        when(userService.usernameExists("joana@gmail.com")).thenReturn(true);

        listener().onMessage(command());

        verify(userService, never()).createReaderAccount(any(), any(), any());
    }

    private AccountCommandsListener listener() {
        return new AccountCommandsListener(idempotentConsumer, codec, userService);
    }

    private Message command() {
        String body =
                codec.write(
                        codec.envelope(
                                "CreateReaderAccount",
                                "event-1",
                                Map.of(
                                        "username", "joana@gmail.com",
                                        "password", "Joaninha123!",
                                        "name", "Joana Silva"),
                                NOW));
        return new Message(body.getBytes(StandardCharsets.UTF_8), new MessageProperties());
    }
}
