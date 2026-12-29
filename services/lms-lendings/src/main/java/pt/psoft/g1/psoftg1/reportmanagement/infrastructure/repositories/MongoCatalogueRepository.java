package pt.psoft.g1.psoftg1.reportmanagement.infrastructure.repositories;

import org.springframework.data.mongodb.repository.MongoRepository;
import pt.psoft.g1.psoftg1.reportmanagement.model.CatalogueEntry;
import pt.psoft.g1.psoftg1.reportmanagement.repositories.CatalogueRepository;

public interface MongoCatalogueRepository
        extends CatalogueRepository, MongoRepository<CatalogueEntry, String> {}
