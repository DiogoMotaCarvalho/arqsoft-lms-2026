package pt.psoft.g1.psoftg1.sagamanagement.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaInstance;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaStatus;
import pt.psoft.g1.psoftg1.sagamanagement.repositories.SagaInstanceRepository;

@ExtendWith(MockitoExtension.class)
class SagaOutcomeAwaiterTest {

    private static final Instant START = Instant.parse("2026-12-29T10:00:00Z");

    @Mock private SagaInstanceRepository sagaRepository;

    @Mock private Clock clock;

    @InjectMocks private SagaOutcomeAwaiter awaiter;

    private SagaInstance saga;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(awaiter, "waitMs", 5000L);
        ReflectionTestUtils.setField(awaiter, "pollMs", 1L);
        saga = SagaInstance.start("GenreConsolidation", "ConsolidateGenre", "{}");
    }

    @Test
    void ensureFinishedSagaIsReturnedAtOnce() {
        saga.complete();
        when(clock.instant()).thenReturn(START);
        when(sagaRepository.findBySagaId(saga.getSagaId())).thenReturn(Optional.of(saga));

        assertThat(awaiter.await(saga.getSagaId()).getStatus()).isEqualTo(SagaStatus.COMPLETED);
        verify(sagaRepository, times(1)).findBySagaId(saga.getSagaId());
    }

    @Test
    void ensureSagaIsReadAgainUntilItFinishes() {
        SagaInstance finished = SagaInstance.start("GenreConsolidation", "ConsolidateGenre", "{}");
        finished.complete();
        when(clock.instant()).thenReturn(START);
        when(sagaRepository.findBySagaId(saga.getSagaId()))
                .thenReturn(Optional.of(saga), Optional.of(finished));

        assertThat(awaiter.await(saga.getSagaId())).isSameAs(finished);
    }

    @Test
    void ensureRunningSagaIsReturnedWhenTheWaitEnds() {
        when(clock.instant()).thenReturn(START, START, START.plusSeconds(5));
        when(sagaRepository.findBySagaId(saga.getSagaId())).thenReturn(Optional.of(saga));

        assertThat(awaiter.await(saga.getSagaId()).getStatus()).isEqualTo(SagaStatus.STARTED);
        verify(sagaRepository, times(2)).findBySagaId(saga.getSagaId());
    }
}
