package pt.psoft.g1.psoftg1.reportmanagement.repositories;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import pt.psoft.g1.psoftg1.reportmanagement.model.LendingFact;

public class InMemoryLendingFactRepository implements LendingFactRepository {

    private final List<LendingFact> facts = new ArrayList<>();

    @Override
    public Optional<LendingFact> findByLendingNumber(String lendingNumber) {
        return facts.stream().filter(f -> f.getLendingNumber().equals(lendingNumber)).findFirst();
    }

    @Override
    public List<LendingFact> findByIsbn(String isbn) {
        return facts.stream().filter(f -> f.getIsbn().equals(isbn)).toList();
    }

    @Override
    public List<LendingFact> findByGenre(String genre) {
        return facts.stream().filter(f -> Objects.equals(f.getGenre(), genre)).toList();
    }

    @Override
    public LendingFact save(LendingFact fact) {
        if (!facts.contains(fact)) {
            facts.add(fact);
        }
        return fact;
    }

    @Override
    public void deleteAll() {
        facts.clear();
    }

    public List<LendingFact> all() {
        return List.copyOf(facts);
    }
}
