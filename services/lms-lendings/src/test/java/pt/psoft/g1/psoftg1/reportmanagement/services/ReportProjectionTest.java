package pt.psoft.g1.psoftg1.reportmanagement.services;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import pt.psoft.g1.psoftg1.lendingmanagement.infrastructure.messaging.CopyPayload;
import pt.psoft.g1.psoftg1.lendingmanagement.infrastructure.messaging.LendingPayload;
import pt.psoft.g1.psoftg1.reportmanagement.model.LendingFact;
import pt.psoft.g1.psoftg1.reportmanagement.repositories.InMemoryCatalogueRepository;
import pt.psoft.g1.psoftg1.reportmanagement.repositories.InMemoryLendingFactRepository;

class ReportProjectionTest {

    private static final String ISBN = "9789720706386";

    private static final String LENDING_NUMBER = "2026/1";

    private static final LocalDate START = LocalDate.of(2026, 3, 10);

    private static final Instant OCCURRED_AT = Instant.parse("2026-03-10T10:00:00Z");

    private static final Instant NOW = Instant.parse("2026-03-10T10:00:00.250Z");

    private final InMemoryLendingFactRepository factRepository =
            new InMemoryLendingFactRepository();

    private final InMemoryCatalogueRepository catalogueRepository =
            new InMemoryCatalogueRepository();

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();

    private final ReportProjection projection =
            new ReportProjection(
                    factRepository,
                    catalogueRepository,
                    new StalenessRecorder(registry),
                    Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void ensureLendingOfCataloguedBookIsDenormalizedWithItsGenre() {
        projection.applyBook(book("Infantil", 0L));

        projection.applyLending(lending(null), OCCURRED_AT);

        LendingFact fact = factRepository.findByLendingNumber(LENDING_NUMBER).orElseThrow();
        assertThat(fact.getGenre()).isEqualTo("Infantil");
        assertThat(fact.getTitle()).isEqualTo("O País");
        assertThat(fact.getAuthors()).containsExactly("Manuel Antonio Pina");
        assertThat(fact.getStartYear()).isEqualTo(2026);
        assertThat(fact.getStartMonth()).isEqualTo(3);
    }

    @Test
    void ensureLendingBeforeItsBookIsDescribedWhenTheBookArrives() {
        projection.applyLending(lending(null), OCCURRED_AT);

        projection.applyBook(book("Infantil", 0L));

        assertThat(factRepository.findByLendingNumber(LENDING_NUMBER).orElseThrow().getGenre())
                .isEqualTo("Infantil");
    }

    @Test
    void ensureReturnedLendingHasItsDurationInDays() {
        projection.applyLending(lending(null), OCCURRED_AT);

        projection.applyLending(lending(START.plusDays(12)), OCCURRED_AT);

        LendingFact fact = factRepository.findByLendingNumber(LENDING_NUMBER).orElseThrow();
        assertThat(fact.getDurationInDays()).isEqualTo(12L);
        assertThat(fact.getReturnedDate()).isEqualTo(START.plusDays(12));
    }

    @Test
    void ensureRepeatedEventLeavesOneFact() {
        projection.applyLending(lending(null), OCCURRED_AT);

        projection.applyLending(lending(null), OCCURRED_AT);

        assertThat(factRepository.all()).hasSize(1);
    }

    @Test
    void ensureLaterRenewalDoesNotClearTheReturn() {
        projection.applyLending(lending(START.plusDays(5)), OCCURRED_AT);

        projection.applyLending(lending(null), OCCURRED_AT);

        assertThat(
                        factRepository
                                .findByLendingNumber(LENDING_NUMBER)
                                .orElseThrow()
                                .getDurationInDays())
                .isEqualTo(5L);
    }

    @Test
    void ensureGenreMergeMovesCatalogueAndFactsToTheTarget() {
        projection.applyBook(book("Infantil", 0L));
        projection.applyLending(lending(null), OCCURRED_AT);

        projection.applyGenreMerge(new GenreMergedPayload("Infantil", "Juvenil"));

        assertThat(catalogueRepository.findByIsbn(ISBN).orElseThrow().getGenre())
                .isEqualTo("Juvenil");
        assertThat(factRepository.findByLendingNumber(LENDING_NUMBER).orElseThrow().getGenre())
                .isEqualTo("Juvenil");
    }

    @Test
    void ensureOlderBookVersionIsIgnored() {
        projection.applyBook(book("Juvenil", 2L));

        projection.applyBook(book("Infantil", 1L));

        assertThat(catalogueRepository.findByIsbn(ISBN).orElseThrow().getGenre())
                .isEqualTo("Juvenil");
    }

    @Test
    void ensureCopyEventKeepsTheGenreOfTheBook() {
        projection.applyBook(book("Infantil", 0L));

        projection.applyCopy(new CopyPayload(ISBN + "-2", ISBN, "Other", "AVAILABLE", 0L));

        assertThat(catalogueRepository.findByIsbn(ISBN).orElseThrow().getGenre())
                .isEqualTo("Infantil");
        assertThat(catalogueRepository.findByIsbn(ISBN).orElseThrow().getTitle())
                .isEqualTo("O País");
    }

    @Test
    void ensureCopyEventGivesUnknownBookItsTitle() {
        projection.applyCopy(new CopyPayload(ISBN + "-2", ISBN, "O País", "AVAILABLE", 0L));
        projection.applyLending(lending(null), OCCURRED_AT);

        LendingFact fact = factRepository.findByLendingNumber(LENDING_NUMBER).orElseThrow();
        assertThat(fact.getTitle()).isEqualTo("O País");
        assertThat(fact.getGenre()).isNull();
    }

    @Test
    void ensureStalenessIsRecordedFromTheEventTime() {
        projection.applyLending(lending(null), OCCURRED_AT);

        LendingFact fact = factRepository.findByLendingNumber(LENDING_NUMBER).orElseThrow();
        assertThat(fact.getSourceOccurredAt()).isEqualTo(OCCURRED_AT);
        assertThat(fact.getProjectedAt()).isEqualTo(NOW);
        assertThat(registry.timer("lms.reports.staleness").count()).isEqualTo(1L);
        assertThat(
                        registry.timer("lms.reports.staleness")
                                .totalTime(java.util.concurrent.TimeUnit.MILLISECONDS))
                .isEqualTo(250.0);
    }

    private static BookPayload book(String genre, long version) {
        return new BookPayload(
                ISBN, "O País", genre, List.of("Manuel Antonio Pina"), "Description", version);
    }

    private static LendingPayload lending(LocalDate returnedDate) {
        return new LendingPayload(
                LENDING_NUMBER,
                ISBN + "-1",
                ISBN,
                "2026/1",
                "manuel@gmail.com",
                "919191919",
                START,
                START.plusDays(15),
                returnedDate);
    }
}
