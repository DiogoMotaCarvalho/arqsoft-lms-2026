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
import pt.psoft.g1.psoftg1.readermanagement.infrastructure.messaging.GenreInterestCommandsListener;
import pt.psoft.g1.psoftg1.readermanagement.services.GenreInterestCommand;
import pt.psoft.g1.psoftg1.readermanagement.services.GenreInterestService;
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
class GenreInterestCommandsContractTest {

    private static final String SOURCE = "Romance";

    private static final String TARGET = "Thriller";

    @Mock private ProcessedMessageRepository processedMessages;

    @Mock private GenreInterestService genreInterestService;

    private GenreInterestCommandsListener listener;

    @BeforeEach
    void setUp() {
        MessageCodec codec = new MessageCodec(JsonMapper.builder().build());
        Clock clock = Clock.fixed(Instant.parse("2026-12-29T10:15:30Z"), ZoneOffset.UTC);
        listener =
                new GenreInterestCommandsListener(
                        new IdempotentConsumer(processedMessages, codec, clock),
                        codec,
                        genreInterestService);
    }

    @Pact(consumer = "lms-readers")
    V4Pact replaceGenreInterest(MessagePactBuilder builder) {
        return builder.expectsToReceive("a ReplaceGenreInterest command")
                .withMetadata(
                        EnvelopeContract.route(
                                EnvelopeContract.COMMANDS, "readers.interest.replace-genre"))
                .withContent(
                        EnvelopeContract.sagaEnvelope(
                                "ReplaceGenreInterest",
                                payload ->
                                        payload.stringType("sourceGenreId", SOURCE)
                                                .stringType("targetGenreId", TARGET)))
                .toPact();
    }

    @Test
    @PactTestFor(pactMethod = "replaceGenreInterest")
    void ensureReplaceGenreInterestReplacesForTheSaga(
            List<V4Interaction.AsynchronousMessage> messages) {
        listener.onMessage(new Message(messages.get(0).contentsAsBytes(), new MessageProperties()));

        verify(genreInterestService)
                .replaceGenre(EnvelopeContract.SAGA_ID, new GenreInterestCommand(SOURCE, TARGET));
    }
}
