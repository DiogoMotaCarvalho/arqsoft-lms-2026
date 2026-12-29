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
import pt.psoft.g1.psoftg1.lendingmanagement.infrastructure.messaging.CopyPayload;
import pt.psoft.g1.psoftg1.lendingmanagement.infrastructure.messaging.ReplicaEventsListener;
import pt.psoft.g1.psoftg1.lendingmanagement.infrastructure.messaging.ReplicaUpdater;
import pt.psoft.g1.psoftg1.shared.messaging.IdempotentConsumer;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.ProcessedMessageRepository;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith({MockitoExtension.class, PactConsumerTestExt.class})
@PactTestFor(
        providerName = "lms-books",
        providerType = ProviderType.ASYNCH,
        pactVersion = PactSpecVersion.V4)
@PactDirectory("../lms-books/src/test/resources/pacts")
class CopyEventsContractTest {

    private static final String COPY_ID = "9782826012092-1";

    private static final String ISBN = "9782826012092";

    private static final String TITLE = "O Inspetor Max";

    @Mock private ProcessedMessageRepository processedMessages;

    @Mock private ReplicaUpdater replicaUpdater;

    private ReplicaEventsListener listener;

    @BeforeEach
    void setUp() {
        MessageCodec codec = new MessageCodec(JsonMapper.builder().build());
        Clock clock = Clock.fixed(Instant.parse("2026-12-29T10:15:30Z"), ZoneOffset.UTC);
        listener =
                new ReplicaEventsListener(
                        new IdempotentConsumer(processedMessages, codec, clock),
                        codec,
                        replicaUpdater);
    }

    @Pact(consumer = "lms-lendings")
    V4Pact copyCreated(MessagePactBuilder builder) {
        return builder.expectsToReceive("a CopyCreated event")
                .withMetadata(EnvelopeContract.route(EnvelopeContract.EVENTS, "books.copy.created"))
                .withContent(
                        EnvelopeContract.envelope(
                                "CopyCreated",
                                payload ->
                                        payload.stringType("copyId", COPY_ID)
                                                .stringType("isbn", ISBN)
                                                .stringType("title", TITLE)
                                                .stringValue("status", "AVAILABLE")
                                                .integerType("version", 0)))
                .toPact();
    }

    @Pact(consumer = "lms-lendings")
    V4Pact copyStatusChanged(MessagePactBuilder builder) {
        return builder.expectsToReceive("a CopyStatusChanged event")
                .withMetadata(
                        EnvelopeContract.route(
                                EnvelopeContract.EVENTS, "books.copy.status-changed"))
                .withContent(
                        EnvelopeContract.envelope(
                                "CopyStatusChanged",
                                payload ->
                                        payload.stringType("copyId", COPY_ID)
                                                .stringType("isbn", ISBN)
                                                .stringType("title", TITLE)
                                                .stringMatcher("status", "AVAILABLE|LENT", "LENT")
                                                .integerType("version", 1)))
                .toPact();
    }

    @Test
    @PactTestFor(pactMethod = "copyCreated")
    void ensureCopyCreatedFeedsTheCopyReplica(List<V4Interaction.AsynchronousMessage> messages) {
        listener.onMessage(amqpMessage(messages));

        verify(replicaUpdater).applyCopy(new CopyPayload(COPY_ID, ISBN, TITLE, "AVAILABLE", 0));
    }

    @Test
    @PactTestFor(pactMethod = "copyStatusChanged")
    void ensureCopyStatusChangedRefreshesTheCopyReplica(
            List<V4Interaction.AsynchronousMessage> messages) {
        listener.onMessage(amqpMessage(messages));

        verify(replicaUpdater).applyCopy(new CopyPayload(COPY_ID, ISBN, TITLE, "LENT", 1));
    }

    private static Message amqpMessage(List<V4Interaction.AsynchronousMessage> messages) {
        return new Message(messages.get(0).contentsAsBytes(), new MessageProperties());
    }
}
