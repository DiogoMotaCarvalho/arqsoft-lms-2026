package pt.psoft.g1.psoftg1.reportmanagement.infrastructure.repositories;

import org.springframework.data.mongodb.repository.MongoRepository;
import pt.psoft.g1.psoftg1.reportmanagement.model.LendingFact;
import pt.psoft.g1.psoftg1.reportmanagement.repositories.LendingFactRepository;

public interface MongoLendingFactRepository
        extends LendingFactRepository, MongoRepository<LendingFact, String> {}
