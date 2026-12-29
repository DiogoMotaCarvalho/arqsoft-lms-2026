package pt.psoft.g1.psoftg1.lendingmanagement.infrastructure.repositories.impl;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.query.Param;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.CopyReplica;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.CopyReplicaRepository;

public interface SpringDataCopyReplicaRepository
        extends CopyReplicaRepository, CrudRepository<CopyReplica, String> {

    @Override
    @Query("SELECT c FROM CopyReplica c WHERE c.copyId = :copyId")
    Optional<CopyReplica> findByCopyId(@Param("copyId") String copyId);

    @Override
    @Query("SELECT c FROM CopyReplica c WHERE c.isbn = :isbn ORDER BY c.copyId")
    List<CopyReplica> findByIsbn(@Param("isbn") String isbn);
}
