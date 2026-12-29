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
import pt.psoft.g1.psoftg1.genremanagement.infrastructure.messaging.GenreCommandsListener;
import pt.psoft.g1.psoftg1.genremanagement.services.GenreCommand;
import pt.psoft.g1.psoftg1.genremanagement.services.GenreConsolidationService;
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
class GenreCommandsContractTest {

    private static final String SOURCE = "Romance";

    private static final String TARGET = "Thriller";

    private static final String ISBN = "9782826012092";

    @Mock private ProcessedMessageRepository processedMessages;

    @Mock private GenreConsolidationService consolidationService;

    private GenreCommandsListener listener;

    @BeforeEach
    void setUp() {
        MessageCodec codec = new MessageCodec(JsonMapper.builder().build());
        Clock clock = Clock.fixed(Instant.parse("2026-12-29T10:15:30Z"), ZoneOffset.UTC);
        listener =
                new GenreCommandsListener(
                        new IdempotentConsumer(processedMessages, codec, clock),
                        codec,
                        consolidationService);
    }

    @Pact(consumer = "lms-books")
    V4Pact consolidateGenre(MessagePactBuilder builder) {
        return builder.expectsToReceive("a ConsolidateGenre command")
                .withMetadata(
                        EnvelopeContract.route(
                                EnvelopeContract.COMMANDS, "books.genre.consolidate"))
                .withContent(pair("ConsolidateGenre"))
                .toPact();
    }

    @Pact(consumer = "lms-books")
    V4Pact finalizeGenreMerge(MessagePactBuilder builder) {
        return builder.expectsToReceive("a FinalizeGenreMerge command")
                .withMetadata(
                        EnvelopeContract.route(
                                EnvelopeContract.COMMANDS, "books.genre.finalize-merge"))
                .withContent(pair("FinalizeGenreMerge"))
                .toPact();
    }

    @Pact(consumer = "lms-books")
    V4Pact revertGenreConsolidation(MessagePactBuilder builder) {
        return builder.expectsToReceive("a RevertGenreConsolidation command")
                .withMetadata(
                        EnvelopeContract.route(
                                EnvelopeContract.COMMANDS, "books.genre.revert-consolidation"))
                .withContent(
                        EnvelopeContract.sagaEnvelope(
                                "RevertGenreConsolidation",
                                payload ->
                                        payload.stringType("sourceGenreId", SOURCE)
                                                .stringType("targetGenreId", TARGET)
                                                .array("isbns")
                                                .stringType(ISBN)
                                                .closeArray()))
                .toPact();
    }

    @Test
    @PactTestFor(pactMethod = "consolidateGenre")
    void ensureConsolidateGenreConsolidatesForTheSaga(
            List<V4Interaction.AsynchronousMessage> messages) {
        listener.onMessage(amqpMessage(messages));

        verify(consolidationService)
                .consolidate(EnvelopeContract.SAGA_ID, new GenreCommand(SOURCE, TARGET, null));
    }

    @Test
    @PactTestFor(pactMethod = "finalizeGenreMerge")
    void ensureFinalizeGenreMergeFinalizesForTheSaga(
            List<V4Interaction.AsynchronousMessage> messages) {
        listener.onMessage(amqpMessage(messages));

        verify(consolidationService)
                .finalizeMerge(EnvelopeContract.SAGA_ID, new GenreCommand(SOURCE, TARGET, null));
    }

    @Test
    @PactTestFor(pactMethod = "revertGenreConsolidation")
    void ensureRevertGenreConsolidationRestoresTheMovedBooks(
            List<V4Interaction.AsynchronousMessage> messages) {
        listener.onMessage(amqpMessage(messages));

        verify(consolidationService)
                .revert(EnvelopeContract.SAGA_ID, new GenreCommand(SOURCE, TARGET, List.of(ISBN)));
    }

    private static DslPart pair(String type) {
        return EnvelopeContract.sagaEnvelope(
                type,
                payload ->
                        payload.stringType("sourceGenreId", SOURCE)
                                .stringType("targetGenreId", TARGET));
    }

    private static Message amqpMessage(List<V4Interaction.AsynchronousMessage> messages) {
        return new Message(messages.get(0).contentsAsBytes(), new MessageProperties());
    }
}
