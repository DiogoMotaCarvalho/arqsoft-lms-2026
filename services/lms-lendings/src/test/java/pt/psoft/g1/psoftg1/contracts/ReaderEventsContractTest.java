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
import pt.psoft.g1.psoftg1.lendingmanagement.infrastructure.messaging.ReaderPayload;
import pt.psoft.g1.psoftg1.lendingmanagement.infrastructure.messaging.ReplicaEventsListener;
import pt.psoft.g1.psoftg1.lendingmanagement.infrastructure.messaging.ReplicaUpdater;
import pt.psoft.g1.psoftg1.shared.messaging.IdempotentConsumer;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.ProcessedMessageRepository;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith({MockitoExtension.class, PactConsumerTestExt.class})
@PactTestFor(
        providerName = "lms-readers",
        providerType = ProviderType.ASYNCH,
        pactVersion = PactSpecVersion.V4)
@PactDirectory("../lms-readers/src/test/resources/pacts")
class ReaderEventsContractTest {

    private static final String READER_NUMBER = "2026/7";

    private static final String USER_ID = "manuel@gmail.com";

    private static final String PHONE_NUMBER = "919191919";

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
    V4Pact readerRegistered(MessagePactBuilder builder) {
        return builder.expectsToReceive("a ReaderRegistered event")
                .withMetadata(
                        EnvelopeContract.route(
                                EnvelopeContract.EVENTS, "readers.reader.registered"))
                .withContent(reader("ReaderRegistered", 0))
                .toPact();
    }

    @Pact(consumer = "lms-lendings")
    V4Pact readerUpdated(MessagePactBuilder builder) {
        return builder.expectsToReceive("a ReaderUpdated event")
                .withMetadata(
                        EnvelopeContract.route(EnvelopeContract.EVENTS, "readers.reader.updated"))
                .withContent(reader("ReaderUpdated", 1))
                .toPact();
    }

    @Pact(consumer = "lms-lendings")
    V4Pact readerStatusChanged(MessagePactBuilder builder) {
        return builder.expectsToReceive("a ReaderStatusChanged event")
                .withMetadata(
                        EnvelopeContract.route(
                                EnvelopeContract.EVENTS, "readers.reader.status-changed"))
                .withContent(reader("ReaderStatusChanged", 1, "BLOCKED"))
                .toPact();
    }

    @Test
    @PactTestFor(pactMethod = "readerRegistered")
    void ensureReaderRegisteredFeedsTheReaderReplica(
            List<V4Interaction.AsynchronousMessage> messages) {
        listener.onMessage(amqpMessage(messages));

        verify(replicaUpdater)
                .applyReader(new ReaderPayload(READER_NUMBER, USER_ID, PHONE_NUMBER, "ACTIVE", 0));
    }

    @Test
    @PactTestFor(pactMethod = "readerUpdated")
    void ensureReaderUpdatedRefreshesTheReaderReplica(
            List<V4Interaction.AsynchronousMessage> messages) {
        listener.onMessage(amqpMessage(messages));

        verify(replicaUpdater)
                .applyReader(new ReaderPayload(READER_NUMBER, USER_ID, PHONE_NUMBER, "ACTIVE", 1));
    }

    @Test
    @PactTestFor(pactMethod = "readerStatusChanged")
    void ensureReaderStatusChangedBlocksTheReaderReplica(
            List<V4Interaction.AsynchronousMessage> messages) {
        listener.onMessage(amqpMessage(messages));

        verify(replicaUpdater)
                .applyReader(new ReaderPayload(READER_NUMBER, USER_ID, PHONE_NUMBER, "BLOCKED", 1));
    }

    private static DslPart reader(String type, long version) {
        return reader(type, version, "ACTIVE");
    }

    private static DslPart reader(String type, long version, String status) {
        return EnvelopeContract.envelope(
                type,
                payload ->
                        payload.stringMatcher("readerNumber", "\\d{4}/\\d+", READER_NUMBER)
                                .stringType("userId", USER_ID)
                                .stringType("phoneNumber", PHONE_NUMBER)
                                .stringMatcher("status", "ACTIVE|CLOSED|BLOCKED", status)
                                .integerType("version", version));
    }

    private static Message amqpMessage(List<V4Interaction.AsynchronousMessage> messages) {
        return new Message(messages.get(0).contentsAsBytes(), new MessageProperties());
    }
}
