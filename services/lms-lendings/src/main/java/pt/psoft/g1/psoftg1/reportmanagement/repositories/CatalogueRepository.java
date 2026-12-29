package pt.psoft.g1.psoftg1.reportmanagement.repositories;

import java.util.List;
import java.util.Optional;
import pt.psoft.g1.psoftg1.reportmanagement.model.CatalogueEntry;

public interface CatalogueRepository {

    Optional<CatalogueEntry> findByIsbn(String isbn);

    List<CatalogueEntry> findByGenre(String genre);

    CatalogueEntry save(CatalogueEntry entry);
}
