package pt.psoft.g1.psoftg1.sagamanagement.services;

import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaInstance;
import pt.psoft.g1.psoftg1.sagamanagement.repositories.SagaInstanceRepository;

@Component
@RequiredArgsConstructor
public class SagaOutcomeAwaiter {

    private final SagaInstanceRepository sagaRepository;

    private final Clock clock;

    @Value("${lms.saga.wait-ms:5000}")
    private long waitMs;

    @Value("${lms.saga.poll-ms:100}")
    private long pollMs;

    public SagaInstance await(String sagaId) {
        Instant deadline = clock.instant().plusMillis(waitMs);
        SagaInstance saga = find(sagaId);
        while (!saga.isFinished() && clock.instant().isBefore(deadline)) {
            pause();
            saga = find(sagaId);
        }
        return saga;
    }

    private SagaInstance find(String sagaId) {
        return sagaRepository
                .findBySagaId(sagaId)
                .orElseThrow(() -> new IllegalStateException("Saga " + sagaId + " not found"));
    }

    private void pause() {
        try {
            Thread.sleep(pollMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for a saga", e);
        }
    }
}
