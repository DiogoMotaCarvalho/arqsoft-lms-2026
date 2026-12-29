package pt.psoft.g1.psoftg1.genremanagement.infrastructure.messaging;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import pt.psoft.g1.psoftg1.genremanagement.services.GenreCommand;
import pt.psoft.g1.psoftg1.genremanagement.services.GenreConsolidationService;
import pt.psoft.g1.psoftg1.shared.messaging.IdempotentConsumer;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.ProcessedMessageRepository;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class GenreCommandsListenerTest {

    private static final Instant NOW = Instant.parse("2026-12-29T10:15:30Z");

    private static final String SAGA = "saga-1";

    private static final GenreCommand COMMAND =
            new GenreCommand("Romance", "Thriller", List.of("9782826012092"));

    @Mock private GenreConsolidationService consolidationService;

    @Mock private ProcessedMessageRepository processedMessageRepository;

    @Spy private MessageCodec codec = new MessageCodec(JsonMapper.builder().build());

    @Spy private Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    @InjectMocks private IdempotentConsumer idempotentConsumer;

    private GenreCommandsListener listener() {
        return new GenreCommandsListener(idempotentConsumer, codec, consolidationService);
    }

    @Test
    void ensureConsolidateGenreConsolidatesWithTheSagaId() {
        listener().onMessage(message("ConsolidateGenre"));

        verify(consolidationService).consolidate(SAGA, COMMAND);
    }

    @Test
    void ensureFinalizeGenreMergeFinalizesTheMerge() {
        listener().onMessage(message("FinalizeGenreMerge"));

        verify(consolidationService).finalizeMerge(SAGA, COMMAND);
    }

    @Test
    void ensureRevertGenreConsolidationRevertsTheConsolidation() {
        listener().onMessage(message("RevertGenreConsolidation"));

        verify(consolidationService).revert(SAGA, COMMAND);
    }

    @Test
    void ensureOtherCommandsAreIgnored() {
        listener().onMessage(message("RenameGenre"));

        verifyNoInteractions(consolidationService);
    }

    private Message message(String type) {
        String body = codec.write(codec.envelope(type, SAGA, COMMAND, NOW));
        return new Message(body.getBytes(StandardCharsets.UTF_8), new MessageProperties());
    }
}
