package pt.psoft.g1.psoftg1.lendingmanagement.infrastructure.repositories.impl;

import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.query.Param;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.ReaderReplica;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.ReaderReplicaRepository;

public interface SpringDataReaderReplicaRepository
        extends ReaderReplicaRepository, CrudRepository<ReaderReplica, String> {

    @Override
    @Query("SELECT r FROM ReaderReplica r WHERE r.readerNumber = :readerNumber")
    Optional<ReaderReplica> findByReaderNumber(@Param("readerNumber") String readerNumber);

    @Override
    @Query("SELECT r FROM ReaderReplica r WHERE r.userId = :userId")
    Optional<ReaderReplica> findByUserId(@Param("userId") String userId);
}
