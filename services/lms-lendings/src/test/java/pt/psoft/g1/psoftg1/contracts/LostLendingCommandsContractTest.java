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
import pt.psoft.g1.psoftg1.lendingmanagement.infrastructure.messaging.LostLendingCommandsListener;
import pt.psoft.g1.psoftg1.lendingmanagement.services.LostLendingCommand;
import pt.psoft.g1.psoftg1.lendingmanagement.services.LostLendingService;
import pt.psoft.g1.psoftg1.shared.messaging.IdempotentConsumer;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.ProcessedMessageRepository;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith({MockitoExtension.class, PactConsumerTestExt.class})
@PactTestFor(
        providerName = "lms-library-process",
        providerType = ProviderType.ASYNCH,
        pactVersion = PactSpecVersion.V4)
@PactDirectory("../lms-library-process/src/test/resources/pacts")
class LostLendingCommandsContractTest {

    private static final String LENDING_NUMBER = "2025/7";

    private static final String SAGA_ID = "0b8f5c3e-6d1a-4f2b-9c7e-2a4d6f8b1c3e";

    @Mock private ProcessedMessageRepository processedMessages;

    @Mock private LostLendingService lostLendingService;

    private LostLendingCommandsListener listener;

    @BeforeEach
    void setUp() {
        MessageCodec codec = new MessageCodec(JsonMapper.builder().build());
        Clock clock = Clock.fixed(Instant.parse("2026-12-29T10:15:30Z"), ZoneOffset.UTC);
        listener =
                new LostLendingCommandsListener(
                        new IdempotentConsumer(processedMessages, codec, clock),
                        codec,
                        lostLendingService);
    }

    @Pact(consumer = "lms-lendings")
    V4Pact closeLendingAsLost(MessagePactBuilder builder) {
        return command(builder, "CloseLendingAsLost", "lendings.lending.close-as-lost");
    }

    @Pact(consumer = "lms-lendings")
    V4Pact reopenLending(MessagePactBuilder builder) {
        return command(builder, "ReopenLending", "lendings.lending.reopen");
    }

    @Test
    @PactTestFor(pactMethod = "closeLendingAsLost")
    void ensureCloseLendingAsLostClosesTheLending(
            List<V4Interaction.AsynchronousMessage> messages) {
        listener.onMessage(amqpMessage(messages));

        verify(lostLendingService).closeAsLost(SAGA_ID, new LostLendingCommand(LENDING_NUMBER));
    }

    @Test
    @PactTestFor(pactMethod = "reopenLending")
    void ensureReopenLendingReopensTheLending(List<V4Interaction.AsynchronousMessage> messages) {
        listener.onMessage(amqpMessage(messages));

        verify(lostLendingService).reopen(SAGA_ID, new LostLendingCommand(LENDING_NUMBER));
    }

    private static V4Pact command(MessagePactBuilder builder, String type, String routingKey) {
        return builder.expectsToReceive("a " + type + " command")
                .withMetadata(EnvelopeContract.route("lms.commands", routingKey))
                .withContent(
                        EnvelopeContract.envelope(
                                type,
                                payload ->
                                        payload.stringMatcher(
                                                "lendingNumber", "\\d{4}/\\d+", LENDING_NUMBER)))
                .toPact();
    }

    private static Message amqpMessage(List<V4Interaction.AsynchronousMessage> messages) {
        return new Message(messages.get(0).contentsAsBytes(), new MessageProperties());
    }
}
