package pt.psoft.g1.psoftg1.genreconsolidation.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static pt.psoft.g1.psoftg1.genreconsolidation.services.GenreConsolidationMessages.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaInstance;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaStatus;
import pt.psoft.g1.psoftg1.sagamanagement.repositories.SagaInstanceRepository;
import pt.psoft.g1.psoftg1.sagamanagement.services.CommandFailure;
import pt.psoft.g1.psoftg1.sagamanagement.services.SagaDataMapper;
import pt.psoft.g1.psoftg1.sagamanagement.services.SagaMessaging;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.MessageEnvelope;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class GenreConsolidationSagaTest {

    private static final String SOURCE = "Romance";

    private static final String TARGET = "Thriller";

    private static final List<String> ISBNS = List.of("9782826012092", "9789720706386");

    @Mock private SagaMessaging messaging;

    @Mock private SagaInstanceRepository sagaRepository;

    @Spy private SagaDataMapper dataMapper = new SagaDataMapper(JsonMapper.builder().build());

    @Spy private MessageCodec codec = new MessageCodec(JsonMapper.builder().build());

    @InjectMocks private GenreConsolidationSaga consolidation;

    private SagaInstance saga;

    @BeforeEach
    void setUp() {
        doAnswer(
                        invocation -> {
                            invocation.<SagaInstance>getArgument(0)
                                    .advanceTo(invocation.getArgument(1));
                            return null;
                        })
                .when(messaging)
                .send(any(), anyString(), anyString(), any());
        when(sagaRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        saga = consolidation.start(SOURCE, TARGET);
    }

    @Test
    void ensureStartSendsConsolidateGenreToBooks() {
        assertThat(saga.getType()).isEqualTo(GenreConsolidationSaga.TYPE);
        assertThat(saga.getCurrentStep()).isEqualTo(CONSOLIDATE_GENRE);
        verify(messaging)
                .send(saga, CONSOLIDATE_GENRE, CONSOLIDATE_GENRE_KEY, new GenrePair(SOURCE, TARGET));
        verify(sagaRepository).save(saga);
    }

    @Test
    void ensureHappyPathReplacesInterestsFinalizesAndCompletesWithCounts() {
        consolidation.onReply(saga, reply(GENRE_CONSOLIDATED, Map.of("movedIsbns", ISBNS)));
        consolidation.onReply(saga, reply(GENRE_INTEREST_REPLACED, Map.of("readersUpdated", 7)));
        consolidation.onReply(saga, reply(GENRE_MERGE_FINALIZED, Map.of()));

        verify(messaging)
                .send(
                        saga,
                        REPLACE_GENRE_INTEREST,
                        REPLACE_GENRE_INTEREST_KEY,
                        new GenrePair(SOURCE, TARGET));
        verify(messaging)
                .send(
                        saga,
                        FINALIZE_GENRE_MERGE,
                        FINALIZE_GENRE_MERGE_KEY,
                        new GenrePair(SOURCE, TARGET));
        assertThat(saga.getStatus()).isEqualTo(SagaStatus.COMPLETED);
        GenreConsolidationData data = dataMapper.read(saga, GenreConsolidationData.class);
        assertThat(data.booksMoved()).isEqualTo(2);
        assertThat(data.readersUpdated()).isEqualTo(7);
        assertThat(data.movedIsbns()).isEqualTo(ISBNS);
    }

    @Test
    void ensureRejectedConsolidationEndsCompensatedWithoutFurtherCommands() {
        consolidation.onFailure(saga, new CommandFailure(CONSOLIDATE_GENRE, "target is merged"));

        assertThat(saga.getStatus()).isEqualTo(SagaStatus.COMPENSATED);
        assertThat(saga.getFailureReason()).isEqualTo("target is merged");
        verify(messaging, never()).send(any(), anyString(), anyString(), any(GenreRevert.class));
    }

    @Test
    void ensureFailedInterestReplacementRevertsTheConsolidation() {
        consolidation.onReply(saga, reply(GENRE_CONSOLIDATED, Map.of("movedIsbns", ISBNS)));

        consolidation.onFailure(saga, new CommandFailure(REPLACE_GENRE_INTEREST, "db down"));

        verify(messaging)
                .send(
                        saga,
                        REVERT_GENRE_CONSOLIDATION,
                        REVERT_GENRE_CONSOLIDATION_KEY,
                        new GenreRevert(SOURCE, TARGET, ISBNS));
        assertThat(saga.getStatus()).isEqualTo(SagaStatus.COMPENSATING);
        assertThat(saga.getFailureReason()).isEqualTo("db down");
    }

    @Test
    void ensureRevertReplyEndsTheSagaCompensated() {
        consolidation.onReply(saga, reply(GENRE_CONSOLIDATED, Map.of("movedIsbns", ISBNS)));
        consolidation.onFailure(saga, new CommandFailure(REPLACE_GENRE_INTEREST, "db down"));

        consolidation.onReply(saga, reply(GENRE_CONSOLIDATION_REVERTED, Map.of()));

        assertThat(saga.getStatus()).isEqualTo(SagaStatus.COMPENSATED);
    }

    @Test
    void ensureReplyForAnotherStepIsIgnored() {
        consolidation.onReply(saga, reply(GENRE_MERGE_FINALIZED, Map.of()));

        assertThat(saga.getStatus()).isEqualTo(SagaStatus.STARTED);
        assertThat(saga.getCurrentStep()).isEqualTo(CONSOLIDATE_GENRE);
    }

    @Test
    void ensureFailureOfAnotherStepIsIgnored() {
        consolidation.onFailure(saga, new CommandFailure(REPLACE_GENRE_INTEREST, "late"));

        assertThat(saga.getStatus()).isEqualTo(SagaStatus.STARTED);
    }

    @Test
    void ensureFailedFinalizationKeepsTheSagaRunning() {
        consolidation.onReply(saga, reply(GENRE_CONSOLIDATED, Map.of("movedIsbns", ISBNS)));
        consolidation.onReply(saga, reply(GENRE_INTEREST_REPLACED, Map.of("readersUpdated", 7)));

        consolidation.onFailure(saga, new CommandFailure(FINALIZE_GENRE_MERGE, "db down"));

        assertThat(saga.getStatus()).isEqualTo(SagaStatus.STARTED);
        assertThat(saga.getCurrentStep()).isEqualTo(FINALIZE_GENRE_MERGE);
    }

    private MessageEnvelope reply(String type, Object payload) {
        return codec.envelope(type, saga.getSagaId(), payload, Instant.now());
    }
}
