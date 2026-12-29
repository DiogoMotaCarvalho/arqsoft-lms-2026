package pt.psoft.g1.psoftg1.contracts;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static pt.psoft.g1.psoftg1.genreconsolidation.services.GenreConsolidationMessages.*;

import au.com.dius.pact.provider.MessageAndMetadata;
import au.com.dius.pact.provider.PactVerifyProvider;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import pt.psoft.g1.psoftg1.genreconsolidation.services.GenreConsolidationSaga;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaInstance;
import pt.psoft.g1.psoftg1.sagamanagement.repositories.SagaInstanceRepository;
import pt.psoft.g1.psoftg1.sagamanagement.services.CommandFailure;
import pt.psoft.g1.psoftg1.sagamanagement.services.SagaDataMapper;
import pt.psoft.g1.psoftg1.sagamanagement.services.SagaMessaging;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.MessageEnvelope;
import pt.psoft.g1.psoftg1.shared.messaging.Outbox;
import pt.psoft.g1.psoftg1.shared.messaging.OutboxRepository;
import tools.jackson.databind.json.JsonMapper;

public class LibraryProcessMessages {

    static final String PACKAGE = "pt.psoft.g1.psoftg1.contracts";

    private static final Instant NOW = Instant.parse("2026-12-29T10:15:30Z");

    private final OutboxRepository outboxRepository = mock(OutboxRepository.class);

    private final SagaInstanceRepository sagaRepository = mock(SagaInstanceRepository.class);

    private final MessageCodec codec = new MessageCodec(JsonMapper.builder().build());

    private final GenreConsolidationSaga consolidation =
            new GenreConsolidationSaga(
                    new SagaMessaging(
                            new Outbox(outboxRepository, codec, Clock.fixed(NOW, ZoneOffset.UTC))),
                    sagaRepository,
                    new SagaDataMapper(JsonMapper.builder().build()),
                    codec);

    @PactVerifyProvider("a ConsolidateGenre command")
    public MessageAndMetadata consolidateGenre() {
        start();
        return PublishedMessage.of(outboxRepository, CONSOLIDATE_GENRE);
    }

    @PactVerifyProvider("a ReplaceGenreInterest command")
    public MessageAndMetadata replaceGenreInterest() {
        SagaInstance saga = start();
        consolidation.onReply(saga, reply(saga, GENRE_CONSOLIDATED, Map.of("movedIsbns", isbns())));
        return PublishedMessage.of(outboxRepository, REPLACE_GENRE_INTEREST);
    }

    @PactVerifyProvider("a FinalizeGenreMerge command")
    public MessageAndMetadata finalizeGenreMerge() {
        SagaInstance saga = start();
        consolidation.onReply(saga, reply(saga, GENRE_CONSOLIDATED, Map.of("movedIsbns", isbns())));
        consolidation.onReply(
                saga, reply(saga, GENRE_INTEREST_REPLACED, Map.of("readersUpdated", 1)));
        return PublishedMessage.of(outboxRepository, FINALIZE_GENRE_MERGE);
    }

    @PactVerifyProvider("a RevertGenreConsolidation command")
    public MessageAndMetadata revertGenreConsolidation() {
        SagaInstance saga = start();
        consolidation.onReply(saga, reply(saga, GENRE_CONSOLIDATED, Map.of("movedIsbns", isbns())));
        consolidation.onFailure(
                saga, new CommandFailure(REPLACE_GENRE_INTEREST, "Readers could not be updated"));
        return PublishedMessage.of(outboxRepository, REVERT_GENRE_CONSOLIDATION);
    }

    private SagaInstance start() {
        when(sagaRepository.save(any())).thenAnswer(call -> call.getArgument(0));
        return consolidation.start("Romance", "Thriller");
    }

    private MessageEnvelope reply(SagaInstance saga, String type, Map<String, Object> payload) {
        return codec.envelope(type, saga.getSagaId(), payload, NOW);
    }

    private static List<String> isbns() {
        return List.of("9782826012092");
    }
}
