package pt.psoft.g1.psoftg1.reportmanagement.repositories;

import java.util.List;
import java.util.Optional;
import pt.psoft.g1.psoftg1.reportmanagement.model.LendingFact;

public interface LendingFactRepository {

    Optional<LendingFact> findByLendingNumber(String lendingNumber);

    List<LendingFact> findByIsbn(String isbn);

    List<LendingFact> findByGenre(String genre);

    LendingFact save(LendingFact fact);

    void deleteAll();
}
