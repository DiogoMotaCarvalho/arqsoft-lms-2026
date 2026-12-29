package pt.psoft.g1.psoftg1.sagamanagement.infrastructure.repositories.impl;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.query.Param;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaInstance;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaStatus;
import pt.psoft.g1.psoftg1.sagamanagement.repositories.SagaInstanceRepository;

public interface SpringDataSagaInstanceRepository
        extends SagaInstanceRepository, CrudRepository<SagaInstance, String> {

    @Override
    @Query("SELECT s FROM SagaInstance s WHERE s.sagaId = :sagaId")
    Optional<SagaInstance> findBySagaId(@Param("sagaId") String sagaId);

    @Override
    @Query("SELECT s FROM SagaInstance s WHERE s.status = :status ORDER BY s.startedAt")
    List<SagaInstance> findByStatus(@Param("status") SagaStatus status);
}
