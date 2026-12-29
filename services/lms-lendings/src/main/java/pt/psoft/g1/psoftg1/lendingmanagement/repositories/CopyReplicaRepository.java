package pt.psoft.g1.psoftg1.lendingmanagement.repositories;

import java.util.List;
import java.util.Optional;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.CopyReplica;

public interface CopyReplicaRepository {

    Optional<CopyReplica> findByCopyId(String copyId);

    List<CopyReplica> findByIsbn(String isbn);

    CopyReplica save(CopyReplica copy);
}
