package pt.psoft.g1.psoftg1.contracts;

import static org.mockito.Mockito.verify;

import au.com.dius.pact.consumer.MessagePactBuilder;
import au.com.dius.pact.consumer.junit5.PactConsumerTestExt;
import au.com.dius.pact.consumer.junit5.PactTestFor;
import au.com.dius.pact.consumer.junit5.ProviderType;
import au.com.dius.pact.core.model.PactSpecVersion;
import au.com.dius.pact.core.model.V4Interaction;
import au.com.dius.pact.core.model.V4Pact;
import au.com.dius.pact.core.model.annotations.Pact;
import au.com.dius.pact.core.model.annotations.PactDirectory;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import pt.psoft.g1.psoftg1.shared.messaging.IdempotentConsumer;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.ProcessedMessageRepository;
import pt.psoft.g1.psoftg1.usermanagement.infrastructure.messaging.AccountCommandsListener;
import pt.psoft.g1.psoftg1.usermanagement.services.UserService;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith({MockitoExtension.class, PactConsumerTestExt.class})
@PactTestFor(
        providerName = "lms-readers",
        providerType = ProviderType.ASYNCH,
        pactVersion = PactSpecVersion.V4)
@PactDirectory("../lms-readers/src/test/resources/pacts")
class AccountCommandsContractTest {

    private static final String USERNAME = "manuel@gmail.com";

    private static final String PASSWORD = "Manuelino123!";

    private static final String NAME = "Manuel Coives";

    @Mock private ProcessedMessageRepository processedMessages;

    @Mock private UserService userService;

    private AccountCommandsListener listener;

    @BeforeEach
    void setUp() {
        MessageCodec codec = new MessageCodec(JsonMapper.builder().build());
        Clock clock = Clock.fixed(Instant.parse("2026-12-29T10:15:30Z"), ZoneOffset.UTC);
        listener =
                new AccountCommandsListener(
                        new IdempotentConsumer(processedMessages, codec, clock),
                        codec,
                        userService);
    }

    @Pact(consumer = "lms-authnusers")
    V4Pact createReaderAccount(MessagePactBuilder builder) {
        return builder.expectsToReceive("a CreateReaderAccount command")
                .withMetadata(
                        EnvelopeContract.route(
                                EnvelopeContract.COMMANDS,
                                AccountCommandsListener.CREATE_READER_ACCOUNT))
                .withContent(
                        EnvelopeContract.envelope(
                                "CreateReaderAccount",
                                payload ->
                                        payload.stringType("username", USERNAME)
                                                .stringType("password", PASSWORD)
                                                .stringType("name", NAME)))
                .toPact();
    }

    @Test
    @PactTestFor(pactMethod = "createReaderAccount")
    void ensureCreateReaderAccountCreatesTheAccount(
            List<V4Interaction.AsynchronousMessage> messages) {
        listener.onMessage(new Message(messages.get(0).contentsAsBytes(), new MessageProperties()));

        verify(userService).createReaderAccount(USERNAME, PASSWORD, NAME);
    }
}
