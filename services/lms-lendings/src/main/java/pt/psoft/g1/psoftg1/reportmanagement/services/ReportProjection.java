package pt.psoft.g1.psoftg1.reportmanagement.services;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import pt.psoft.g1.psoftg1.lendingmanagement.infrastructure.messaging.CopyPayload;
import pt.psoft.g1.psoftg1.lendingmanagement.infrastructure.messaging.LendingPayload;
import pt.psoft.g1.psoftg1.reportmanagement.model.CatalogueEntry;
import pt.psoft.g1.psoftg1.reportmanagement.model.LendingFact;
import pt.psoft.g1.psoftg1.reportmanagement.repositories.CatalogueRepository;
import pt.psoft.g1.psoftg1.reportmanagement.repositories.LendingFactRepository;

@Service
@RequiredArgsConstructor
public class ReportProjection {

    private final LendingFactRepository lendingFactRepository;

    private final CatalogueRepository catalogueRepository;

    private final StalenessRecorder stalenessRecorder;

    private final Clock clock;

    public void applyLending(LendingPayload lending, Instant occurredAt) {
        LendingFact fact =
                lendingFactRepository
                        .findByLendingNumber(lending.lendingNumber())
                        .orElseGet(() -> newFact(lending));
        fact.returnedOn(lending.returnedDate());
        Instant now = clock.instant();
        fact.projected(occurredAt, now);
        lendingFactRepository.save(fact);
        stalenessRecorder.record(Duration.between(occurredAt, now));
    }

    private LendingFact newFact(LendingPayload lending) {
        LendingFact fact =
                new LendingFact(lending.lendingNumber(), lending.isbn(), lending.startDate());
        catalogueRepository.findByIsbn(lending.isbn()).ifPresent(fact::describe);
        return fact;
    }

    public void applyCopy(CopyPayload copy) {
        CatalogueEntry entry =
                catalogueRepository
                        .findByIsbn(copy.isbn())
                        .orElseGet(() -> new CatalogueEntry(copy.isbn(), copy.title()));
        entry.entitle(copy.title());
        catalogueRepository.save(entry);
        describeFacts(entry);
    }

    public void applyBook(BookPayload book) {
        CatalogueEntry entry =
                catalogueRepository
                        .findByIsbn(book.isbn())
                        .orElseGet(() -> new CatalogueEntry(book.isbn(), book.title()));
        entry.describe(
                book.title(), book.genre(), book.authors(), book.description(), book.version());
        catalogueRepository.save(entry);
        describeFacts(entry);
    }

    private void describeFacts(CatalogueEntry entry) {
        lendingFactRepository
                .findByIsbn(entry.getIsbn())
                .forEach(
                        fact -> {
                            fact.describe(entry);
                            lendingFactRepository.save(fact);
                        });
    }

    public void applyGenreMerge(GenreMergedPayload merge) {
        catalogueRepository
                .findByGenre(merge.sourceGenre())
                .forEach(
                        entry -> {
                            entry.reclassify(merge.targetGenre());
                            catalogueRepository.save(entry);
                        });
        lendingFactRepository
                .findByGenre(merge.sourceGenre())
                .forEach(
                        fact -> {
                            fact.reclassify(merge.targetGenre());
                            lendingFactRepository.save(fact);
                        });
    }
}
