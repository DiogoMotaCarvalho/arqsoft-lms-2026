package pt.psoft.g1.psoftg1.contracts;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import au.com.dius.pact.provider.MessageAndMetadata;
import au.com.dius.pact.provider.PactVerifyProvider;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import org.mockito.ArgumentCaptor;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.Outbox;
import pt.psoft.g1.psoftg1.shared.messaging.OutboxMessage;
import pt.psoft.g1.psoftg1.shared.messaging.OutboxRepository;
import pt.psoft.g1.psoftg1.usermanagement.model.Reader;
import pt.psoft.g1.psoftg1.usermanagement.repositories.UserRepository;
import pt.psoft.g1.psoftg1.usermanagement.services.AccountDisablingService;
import pt.psoft.g1.psoftg1.usermanagement.services.DisableUserCommand;
import tools.jackson.databind.json.JsonMapper;

public class AuthnUsersMessages {

    static final String PACKAGE = "pt.psoft.g1.psoftg1.contracts";

    private static final String USERNAME = "manuel@gmail.com";

    private final OutboxRepository outboxRepository = mock(OutboxRepository.class);

    private final UserRepository userRepository = mock(UserRepository.class);

    private final AccountDisablingService accountDisablingService =
            new AccountDisablingService(
                    userRepository,
                    new Outbox(
                            outboxRepository,
                            new MessageCodec(JsonMapper.builder().build()),
                            Clock.fixed(Instant.parse("2026-12-29T10:15:30Z"), ZoneOffset.UTC)));

    @PactVerifyProvider("a UserDisabled reply")
    public MessageAndMetadata userDisabled() {
        when(userRepository.findByUsername(USERNAME))
                .thenReturn(Optional.of(Reader.newReader(USERNAME, "Manuelino123!", "Manuel")));

        accountDisablingService.disable("saga-1", new DisableUserCommand(USERNAME));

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
