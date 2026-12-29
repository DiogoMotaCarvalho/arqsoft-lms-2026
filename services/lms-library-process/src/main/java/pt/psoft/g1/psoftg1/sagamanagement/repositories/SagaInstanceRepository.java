package pt.psoft.g1.psoftg1.sagamanagement.repositories;

import java.util.List;
import java.util.Optional;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaInstance;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaStatus;

public interface SagaInstanceRepository {

    Optional<SagaInstance> findBySagaId(String sagaId);

    List<SagaInstance> findByStatus(SagaStatus status);

    SagaInstance save(SagaInstance saga);
}
