package pt.psoft.g1.psoftg1.reportmanagement.services;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.psoft.g1.psoftg1.lendingmanagement.model.Lending;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.LendingRepository;
import pt.psoft.g1.psoftg1.reportmanagement.model.LendingFact;
import pt.psoft.g1.psoftg1.reportmanagement.repositories.CatalogueRepository;
import pt.psoft.g1.psoftg1.reportmanagement.repositories.LendingFactRepository;

@Service
@RequiredArgsConstructor
public class ReadModelRebuilder {

    private final LendingRepository lendingRepository;

    private final LendingFactRepository lendingFactRepository;

    private final CatalogueRepository catalogueRepository;

    private final Clock clock;

    @Transactional(readOnly = true)
    public int rebuild() {
        List<Lending> lendings = lendingRepository.listAll();
        Instant now = clock.instant();
        lendingFactRepository.deleteAll();
        lendings.forEach(lending -> lendingFactRepository.save(toFact(lending, now)));
        return lendings.size();
    }

    private LendingFact toFact(Lending lending, Instant now) {
        LendingFact fact =
                new LendingFact(
                        lending.getLendingNumber(), lending.getIsbn(), lending.getStartDate());
        fact.entitle(lending.getTitle());
        catalogueRepository.findByIsbn(lending.getIsbn()).ifPresent(fact::describe);
        fact.returnedOn(lending.getReturnedDate());
        fact.projected(null, now);
        return fact;
    }
}
