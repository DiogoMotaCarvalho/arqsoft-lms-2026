package pt.psoft.g1.psoftg1.reportmanagement.repositories;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import pt.psoft.g1.psoftg1.reportmanagement.model.CatalogueEntry;

public class InMemoryCatalogueRepository implements CatalogueRepository {

    private final List<CatalogueEntry> entries = new ArrayList<>();

    @Override
    public Optional<CatalogueEntry> findByIsbn(String isbn) {
        return entries.stream().filter(e -> e.getIsbn().equals(isbn)).findFirst();
    }

    @Override
    public List<CatalogueEntry> findByGenre(String genre) {
        return entries.stream().filter(e -> Objects.equals(e.getGenre(), genre)).toList();
    }

    @Override
    public CatalogueEntry save(CatalogueEntry entry) {
        if (!entries.contains(entry)) {
            entries.add(entry);
        }
        return entry;
    }
}
