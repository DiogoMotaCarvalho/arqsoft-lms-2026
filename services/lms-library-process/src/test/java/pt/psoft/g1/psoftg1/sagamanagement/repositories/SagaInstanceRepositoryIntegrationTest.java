package pt.psoft.g1.psoftg1.sagamanagement.repositories;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaInstance;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaStatus;

@DataJpaTest
class SagaInstanceRepositoryIntegrationTest {

    @Autowired private SagaInstanceRepository sagaInstanceRepository;

    @Test
    void ensureSagaStateIsPersistedAndFoundById() {
        SagaInstance saga = SagaInstance.start("LendingLoss", "CloseLendingAsLost", "{}");
        saga.advanceTo("MarkCopyLost");

        sagaInstanceRepository.save(saga);

        SagaInstance found = sagaInstanceRepository.findBySagaId(saga.getSagaId()).orElseThrow();
        assertThat(found.getCurrentStep()).isEqualTo("MarkCopyLost");
        assertThat(found.getStatus()).isEqualTo(SagaStatus.STARTED);
    }

    @Test
    void ensureSagasAreFoundByStatus() {
        SagaInstance running = SagaInstance.start("GenreConsolidation", "MarkGenreMerged", "{}");
        SagaInstance compensating =
                SagaInstance.start("GenreConsolidation", "MarkGenreMerged", "{}");
        compensating.compensate("target genre not found");
        sagaInstanceRepository.save(running);
        sagaInstanceRepository.save(compensating);

        assertThat(sagaInstanceRepository.findByStatus(SagaStatus.COMPENSATING))
                .extracting(SagaInstance::getSagaId)
                .containsExactly(compensating.getSagaId());
    }
}
