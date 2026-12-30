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
import pt.psoft.g1.psoftg1.bookmanagement.infrastructure.messaging.LendingEventsListener;
import pt.psoft.g1.psoftg1.bookmanagement.services.BookCopyService;
import pt.psoft.g1.psoftg1.shared.messaging.IdempotentConsumer;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.ProcessedMessageRepository;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith({MockitoExtension.class, PactConsumerTestExt.class})
@PactTestFor(
        providerName = "lms-lendings",
        providerType = ProviderType.ASYNCH,
        pactVersion = PactSpecVersion.V4)
@PactDirectory("../lms-lendings/src/test/resources/pacts")
class LendingEventsContractTest {

    private static final String COPY_ID = "9782826012092-1";

    @Mock private ProcessedMessageRepository processedMessages;

    @Mock private BookCopyService bookCopyService;

    private LendingEventsListener listener;

    @BeforeEach
    void setUp() {
        MessageCodec codec = new MessageCodec(JsonMapper.builder().build());
        Clock clock = Clock.fixed(Instant.parse("2026-12-29T10:15:30Z"), ZoneOffset.UTC);
        listener =
                new LendingEventsListener(
                        new IdempotentConsumer(processedMessages, codec, clock),
                        codec,
                        bookCopyService);
    }

    @Pact(consumer = "lms-books")
    V4Pact lendingCreated(MessagePactBuilder builder) {
        return builder.expectsToReceive("a LendingCreated event")
                .withMetadata(
                        EnvelopeContract.route(EnvelopeContract.EVENTS, "lendings.lending.created"))
                .withContent(lending("LendingCreated"))
                .toPact();
    }

    @Pact(consumer = "lms-books")
    V4Pact lendingReturned(MessagePactBuilder builder) {
        return builder.expectsToReceive("a LendingReturned event")
                .withMetadata(
                        EnvelopeContract.route(
                                EnvelopeContract.EVENTS, "lendings.lending.returned"))
                .withContent(lending("LendingReturned"))
                .toPact();
    }

    @Test
    @PactTestFor(pactMethod = "lendingCreated")
    void ensureLendingCreatedLendsTheCopy(List<V4Interaction.AsynchronousMessage> messages) {
        listener.onMessage(amqpMessage(messages));

        verify(bookCopyService).lend(COPY_ID, "2026/5");
    }

    @Test
    @PactTestFor(pactMethod = "lendingReturned")
    void ensureLendingReturnedGivesTheCopyBack(List<V4Interaction.AsynchronousMessage> messages) {
        listener.onMessage(amqpMessage(messages));

        verify(bookCopyService).giveBack(COPY_ID, "2026/5");
    }

    private static DslPart lending(String type) {
        return EnvelopeContract.envelope(
                type,
                payload ->
                        payload.stringMatcher("lendingNumber", "\\d{4}/\\d+", "2026/5")
                                .stringType("copyId", COPY_ID));
    }

    private static Message amqpMessage(List<V4Interaction.AsynchronousMessage> messages) {
        return new Message(messages.get(0).contentsAsBytes(), new MessageProperties());
    }
}
