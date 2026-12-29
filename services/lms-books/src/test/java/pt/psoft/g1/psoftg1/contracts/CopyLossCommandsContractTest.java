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
import pt.psoft.g1.psoftg1.bookmanagement.infrastructure.messaging.CopyLossCommandsListener;
import pt.psoft.g1.psoftg1.bookmanagement.services.CopyLossCommand;
import pt.psoft.g1.psoftg1.bookmanagement.services.CopyLossService;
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
class CopyLossCommandsContractTest {

    private static final String COPY_ID = "9782826012092-1";

    private static final String SAGA_ID = "0b8f5c3e-6d1a-4f2b-9c7e-2a4d6f8b1c3e";

    @Mock private ProcessedMessageRepository processedMessages;

    @Mock private CopyLossService copyLossService;

    private CopyLossCommandsListener listener;

    @BeforeEach
    void setUp() {
        MessageCodec codec = new MessageCodec(JsonMapper.builder().build());
        Clock clock = Clock.fixed(Instant.parse("2026-12-29T10:15:30Z"), ZoneOffset.UTC);
        listener =
                new CopyLossCommandsListener(
                        new IdempotentConsumer(processedMessages, codec, clock),
                        codec,
                        copyLossService);
    }

    @Pact(consumer = "lms-books")
    V4Pact markCopyLost(MessagePactBuilder builder) {
        return command(builder, "MarkCopyLost", "books.copy.mark-lost");
    }

    @Pact(consumer = "lms-books")
    V4Pact restoreLostCopy(MessagePactBuilder builder) {
        return command(builder, "RestoreLostCopy", "books.copy.restore-lost");
    }

    @Test
    @PactTestFor(pactMethod = "markCopyLost")
    void ensureMarkCopyLostMarksTheCopy(List<V4Interaction.AsynchronousMessage> messages) {
        listener.onMessage(amqpMessage(messages));

        verify(copyLossService).markLost(SAGA_ID, new CopyLossCommand(COPY_ID));
    }

    @Test
    @PactTestFor(pactMethod = "restoreLostCopy")
    void ensureRestoreLostCopyRestoresTheCopy(List<V4Interaction.AsynchronousMessage> messages) {
        listener.onMessage(amqpMessage(messages));

        verify(copyLossService).restoreLost(SAGA_ID, new CopyLossCommand(COPY_ID));
    }

    private static V4Pact command(MessagePactBuilder builder, String type, String routingKey) {
        return builder.expectsToReceive("a " + type + " command")
                .withMetadata(EnvelopeContract.route("lms.commands", routingKey))
                .withContent(
                        EnvelopeContract.envelope(
                                type, payload -> payload.stringType("copyId", COPY_ID)))
                .toPact();
    }

    private static Message amqpMessage(List<V4Interaction.AsynchronousMessage> messages) {
        return new Message(messages.get(0).contentsAsBytes(), new MessageProperties());
    }
}
