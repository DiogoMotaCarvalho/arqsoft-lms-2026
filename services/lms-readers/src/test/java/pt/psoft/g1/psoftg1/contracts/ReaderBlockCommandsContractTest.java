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
import pt.psoft.g1.psoftg1.readermanagement.infrastructure.messaging.ReaderBlockCommandsListener;
import pt.psoft.g1.psoftg1.readermanagement.services.ReaderBlockCommand;
import pt.psoft.g1.psoftg1.readermanagement.services.ReaderBlockService;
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
class ReaderBlockCommandsContractTest {

    private static final String READER_NUMBER = "2025/3";

    private static final String SAGA_ID = "0b8f5c3e-6d1a-4f2b-9c7e-2a4d6f8b1c3e";

    @Mock private ProcessedMessageRepository processedMessages;

    @Mock private ReaderBlockService readerBlockService;

    private ReaderBlockCommandsListener listener;

    @BeforeEach
    void setUp() {
        MessageCodec codec = new MessageCodec(JsonMapper.builder().build());
        Clock clock = Clock.fixed(Instant.parse("2026-12-29T10:15:30Z"), ZoneOffset.UTC);
        listener =
                new ReaderBlockCommandsListener(
                        new IdempotentConsumer(processedMessages, codec, clock),
                        codec,
                        readerBlockService);
    }

    @Pact(consumer = "lms-readers")
    V4Pact blockReader(MessagePactBuilder builder) {
        return builder.expectsToReceive("a BlockReader command")
                .withMetadata(EnvelopeContract.route("lms.commands", "readers.reader.block"))
                .withContent(
                        EnvelopeContract.envelope(
                                "BlockReader",
                                payload ->
                                        payload.stringMatcher(
                                                "readerNumber", "\\d{4}/\\d+", READER_NUMBER)))
                .toPact();
    }

    @Test
    @PactTestFor(pactMethod = "blockReader")
    void ensureBlockReaderBlocksTheReader(List<V4Interaction.AsynchronousMessage> messages) {
        listener.onMessage(new Message(messages.get(0).contentsAsBytes(), new MessageProperties()));

        verify(readerBlockService).block(SAGA_ID, new ReaderBlockCommand(READER_NUMBER));
    }
}
