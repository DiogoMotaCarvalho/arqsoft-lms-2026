package pt.psoft.g1.psoftg1.lendingmanagement.repositories;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.CopyReplica;

public class InMemoryCopyReplicaRepository implements CopyReplicaRepository {

    private final List<CopyReplica> copies = new ArrayList<>();

    @Override
    public Optional<CopyReplica> findByCopyId(String copyId) {
        return copies.stream().filter(c -> c.getCopyId().equals(copyId)).findFirst();
    }

    @Override
    public List<CopyReplica> findByIsbn(String isbn) {
        return copies.stream().filter(c -> c.getIsbn().equals(isbn)).toList();
    }

    @Override
    public CopyReplica save(CopyReplica copy) {
        if (!copies.contains(copy)) {
            copies.add(copy);
        }
        return copy;
    }
}
