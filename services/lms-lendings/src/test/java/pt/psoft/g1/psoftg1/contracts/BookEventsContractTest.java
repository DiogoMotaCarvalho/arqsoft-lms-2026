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
import pt.psoft.g1.psoftg1.reportmanagement.infrastructure.messaging.ReportEventsListener;
import pt.psoft.g1.psoftg1.reportmanagement.services.BookPayload;
import pt.psoft.g1.psoftg1.reportmanagement.services.GenreMergedPayload;
import pt.psoft.g1.psoftg1.reportmanagement.services.ReportProjection;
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
class BookEventsContractTest {

    private static final BookPayload BOOK =
            new BookPayload(
                    "9782826012092",
                    "O Inspetor Max",
                    "Infantil",
                    List.of("Manuel Antonio Pina"),
                    "Um cão detetive",
                    0);

    @Mock private ProcessedMessageRepository processedMessages;

    @Mock private ReportProjection projection;

    private ReportEventsListener listener;

    @BeforeEach
    void setUp() {
        MessageCodec codec = new MessageCodec(JsonMapper.builder().build());
        Clock clock = Clock.fixed(Instant.parse("2026-12-29T10:15:30Z"), ZoneOffset.UTC);
        listener =
                new ReportEventsListener(
                        new IdempotentConsumer(processedMessages, codec, clock), codec, projection);
    }

    @Pact(consumer = "lms-lendings")
    V4Pact bookCreated(MessagePactBuilder builder) {
        return builder.expectsToReceive("a BookCreated event")
                .withMetadata(EnvelopeContract.route(EnvelopeContract.EVENTS, "books.book.created"))
                .withContent(book("BookCreated"))
                .toPact();
    }

    @Pact(consumer = "lms-lendings")
    V4Pact bookUpdated(MessagePactBuilder builder) {
        return builder.expectsToReceive("a BookUpdated event")
                .withMetadata(EnvelopeContract.route(EnvelopeContract.EVENTS, "books.book.updated"))
                .withContent(book("BookUpdated"))
                .toPact();
    }

    @Pact(consumer = "lms-lendings")
    V4Pact genreMerged(MessagePactBuilder builder) {
        return builder.expectsToReceive("a GenreMerged event")
                .withMetadata(EnvelopeContract.route(EnvelopeContract.EVENTS, "books.genre.merged"))
                .withContent(
                        EnvelopeContract.envelope(
                                "GenreMerged",
                                payload ->
                                        payload.stringType("sourceGenre", "Romance")
                                                .stringType("targetGenre", "Thriller")))
                .toPact();
    }

    @Test
    @PactTestFor(pactMethod = "bookCreated")
    void ensureBookCreatedFeedsTheReportProjection(
            List<V4Interaction.AsynchronousMessage> messages) {
        listener.onMessage(amqpMessage(messages));

        verify(projection).applyBook(BOOK);
    }

    @Test
    @PactTestFor(pactMethod = "bookUpdated")
    void ensureBookUpdatedRefreshesTheReportProjection(
            List<V4Interaction.AsynchronousMessage> messages) {
        listener.onMessage(amqpMessage(messages));

        verify(projection).applyBook(BOOK);
    }

    @Test
    @PactTestFor(pactMethod = "genreMerged")
    void ensureGenreMergedMovesTheReportsToTheTargetGenre(
            List<V4Interaction.AsynchronousMessage> messages) {
        listener.onMessage(amqpMessage(messages));

        verify(projection).applyGenreMerge(new GenreMergedPayload("Romance", "Thriller"));
    }

    private static DslPart book(String type) {
        return EnvelopeContract.envelope(
                type,
                payload ->
                        payload.stringType("isbn", BOOK.isbn())
                                .stringType("title", BOOK.title())
                                .stringType("genre", BOOK.genre())
                                .stringType("description", BOOK.description())
                                .integerType("version", 0)
                                .array("authors")
                                .stringType(BOOK.authors().get(0))
                                .closeArray());
    }

    private static Message amqpMessage(List<V4Interaction.AsynchronousMessage> messages) {
        return new Message(messages.get(0).contentsAsBytes(), new MessageProperties());
    }
}
