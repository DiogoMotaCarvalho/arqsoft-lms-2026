package pt.psoft.g1.psoftg1.contracts;

import static org.mockito.Mockito.verify;

import au.com.dius.pact.consumer.MessagePactBuilder;
import au.com.dius.pact.consumer.dsl.DslPart;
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
import pt.psoft.g1.psoftg1.lendingmanagement.infrastructure.messaging.LendingSuspensionCommandsListener;
import pt.psoft.g1.psoftg1.lendingmanagement.services.LendingSuspensionCommand;
import pt.psoft.g1.psoftg1.lendingmanagement.services.LendingSuspensionService;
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
class SuspensionCommandsContractTest {

    private static final String READER_NUMBER = "2026/7";

    private static final String SAGA_ID = "0b8f5c3e-6d1a-4f2b-9c7e-2a4d6f8b1c3e";

    @Mock private ProcessedMessageRepository processedMessages;

    @Mock private LendingSuspensionService lendingSuspensionService;

    private LendingSuspensionCommandsListener listener;

    @BeforeEach
    void setUp() {
        MessageCodec codec = new MessageCodec(JsonMapper.builder().build());
        Clock clock = Clock.fixed(Instant.parse("2026-12-29T10:15:30Z"), ZoneOffset.UTC);
        listener =
                new LendingSuspensionCommandsListener(
                        new IdempotentConsumer(processedMessages, codec, clock),
                        codec,
                        lendingSuspensionService);
    }

    @Pact(consumer = "lms-lendings")
    V4Pact suspendLending(MessagePactBuilder builder) {
        return builder.expectsToReceive("a SuspendLending command")
                .withMetadata(
                        EnvelopeContract.route(
                                EnvelopeContract.COMMANDS, "lendings.reader.suspend"))
                .withContent(command("SuspendLending"))
                .toPact();
    }

    @Pact(consumer = "lms-lendings")
    V4Pact resumeLending(MessagePactBuilder builder) {
        return builder.expectsToReceive("a ResumeLending command")
                .withMetadata(
                        EnvelopeContract.route(EnvelopeContract.COMMANDS, "lendings.reader.resume"))
                .withContent(command("ResumeLending"))
                .toPact();
    }

    @Test
    @PactTestFor(pactMethod = "suspendLending")
    void ensureSuspendLendingSuspendsTheReader(List<V4Interaction.AsynchronousMessage> messages) {
        listener.onMessage(amqpMessage(messages));

        verify(lendingSuspensionService)
                .suspend(SAGA_ID, new LendingSuspensionCommand(READER_NUMBER));
    }

    @Test
    @PactTestFor(pactMethod = "resumeLending")
    void ensureResumeLendingResumesTheReader(List<V4Interaction.AsynchronousMessage> messages) {
        listener.onMessage(amqpMessage(messages));

        verify(lendingSuspensionService)
                .resume(SAGA_ID, new LendingSuspensionCommand(READER_NUMBER));
    }

    private static DslPart command(String type) {
        return EnvelopeContract.envelope(
                type,
                payload -> payload.stringMatcher("readerNumber", "\\d{4}/\\d+", READER_NUMBER));
    }

    private static Message amqpMessage(List<V4Interaction.AsynchronousMessage> messages) {
        return new Message(messages.get(0).contentsAsBytes(), new MessageProperties());
    }
}
