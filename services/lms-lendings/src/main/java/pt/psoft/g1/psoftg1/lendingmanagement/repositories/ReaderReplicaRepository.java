package pt.psoft.g1.psoftg1.lendingmanagement.repositories;

import java.util.Optional;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.ReaderReplica;

public interface ReaderReplicaRepository {

    Optional<ReaderReplica> findByReaderNumber(String readerNumber);

    Optional<ReaderReplica> findByReaderNumberForUpdate(String readerNumber);

    Optional<ReaderReplica> findByUserId(String userId);

    ReaderReplica save(ReaderReplica reader);
}
