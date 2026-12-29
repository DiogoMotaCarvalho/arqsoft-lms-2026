package pt.psoft.g1.psoftg1.reportmanagement.services;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import pt.psoft.g1.psoftg1.lendingmanagement.model.Lending;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.CopyReplica;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.CopyStatus;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.MembershipStatus;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.ReaderReplica;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.InMemoryLendingRepository;
import pt.psoft.g1.psoftg1.reportmanagement.model.CatalogueEntry;
import pt.psoft.g1.psoftg1.reportmanagement.model.LendingFact;
import pt.psoft.g1.psoftg1.reportmanagement.repositories.InMemoryCatalogueRepository;
import pt.psoft.g1.psoftg1.reportmanagement.repositories.InMemoryLendingFactRepository;

class ReadModelRebuilderTest {

    private static final String ISBN = "9789720706386";

    private static final Instant NOW = Instant.parse("2026-12-29T12:00:00Z");

    private final InMemoryLendingRepository lendingRepository = new InMemoryLendingRepository();

    private final InMemoryLendingFactRepository factRepository =
            new InMemoryLendingFactRepository();

    private final InMemoryCatalogueRepository catalogueRepository =
            new InMemoryCatalogueRepository();

    private final ReadModelRebuilder rebuilder =
            new ReadModelRebuilder(
                    lendingRepository,
                    factRepository,
                    catalogueRepository,
                    Clock.fixed(NOW, ZoneOffset.UTC));

    private final CopyReplica copy =
            new CopyReplica(ISBN + "-1", ISBN, "O País", CopyStatus.AVAILABLE);

    private final ReaderReplica reader =
            new ReaderReplica("2026/1", "manuel@gmail.com", "919191919", MembershipStatus.ACTIVE);

    @Test
    void ensureRebuildReplaysEveryLendingOfTheWriteModel() {
        lendingRepository.save(lending(1, LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 11)));
        lendingRepository.save(lending(2, LocalDate.of(2026, 4, 1), null));
        CatalogueEntry entry = new CatalogueEntry(ISBN, "O País");
        entry.describe("O País", "Infantil", List.of("Pina"), "D", 0L);
        catalogueRepository.save(entry);

        int rebuilt = rebuilder.rebuild();

        assertThat(rebuilt).isEqualTo(2);
        LendingFact returned = factRepository.findByLendingNumber("2026/1").orElseThrow();
        assertThat(returned.getGenre()).isEqualTo("Infantil");
        assertThat(returned.getDurationInDays()).isEqualTo(10L);
        assertThat(returned.getProjectedAt()).isEqualTo(NOW);
        assertThat(factRepository.findByLendingNumber("2026/2").orElseThrow().getDurationInDays())
                .isNull();
    }

    @Test
    void ensureRebuildDropsFactsThatAreNotInTheWriteModel() {
        factRepository.save(new LendingFact("2020/9", ISBN, LocalDate.of(2020, 1, 1)));

        rebuilder.rebuild();

        assertThat(factRepository.all()).isEmpty();
    }

    @Test
    void ensureRebuildKeepsTheLendingTitleOfAnUncataloguedBook() {
        lendingRepository.save(lending(1, LocalDate.of(2026, 3, 1), null));

        rebuilder.rebuild();

        assertThat(factRepository.findByLendingNumber("2026/1").orElseThrow().getTitle())
                .isEqualTo("O País");
    }

    private Lending lending(int seq, LocalDate start, LocalDate returned) {
        return Lending.newBootstrappingLending(copy, reader, 2026, seq, start, returned, 15, 200);
    }
}
