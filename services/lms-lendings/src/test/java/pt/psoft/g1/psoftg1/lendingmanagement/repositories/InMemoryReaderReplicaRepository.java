package pt.psoft.g1.psoftg1.lendingmanagement.repositories;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.ReaderReplica;

public class InMemoryReaderReplicaRepository implements ReaderReplicaRepository {

    private final List<ReaderReplica> readers = new ArrayList<>();

    @Override
    public Optional<ReaderReplica> findByReaderNumber(String readerNumber) {
        return readers.stream().filter(r -> r.getReaderNumber().equals(readerNumber)).findFirst();
    }

    @Override
    public Optional<ReaderReplica> findByReaderNumberForUpdate(String readerNumber) {
        return findByReaderNumber(readerNumber);
    }

    @Override
    public Optional<ReaderReplica> findByUserId(String userId) {
        return readers.stream().filter(r -> r.getUserId().equals(userId)).findFirst();
    }

    @Override
    public ReaderReplica save(ReaderReplica reader) {
        if (!readers.contains(reader)) {
            readers.add(reader);
        }
        return reader;
    }
}
