package pt.psoft.g1.psoftg1.lendingmanagement.repositories;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import pt.psoft.g1.psoftg1.lendingmanagement.model.Lending;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.CopyReplica;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.CopyStatus;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.MembershipStatus;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.ReaderReplica;
import pt.psoft.g1.psoftg1.shared.services.Page;

@Transactional
@SpringBootTest
public class LendingRepositoryIntegrationTest {

    @Autowired private LendingRepository lendingRepository;
    @Autowired private ReaderReplicaRepository readerRepository;
    @Autowired private CopyReplicaRepository copyRepository;

    private Lending lending;
    private ReaderReplica readerDetails;
    private CopyReplica book;

    @BeforeEach
    public void setUp() {
        book =
                copyRepository.save(
                        new CopyReplica(
                                "9782826012092-1",
                                "9782826012092",
                                "O Inspetor Max",
                                CopyStatus.AVAILABLE));
        readerDetails =
                readerRepository.save(
                        new ReaderReplica(
                                LocalDate.now().getYear() + "/1",
                                "manuel@gmail.com",
                                "919191919",
                                MembershipStatus.ACTIVE));

        // Create and save the lending
        lending =
                Lending.newBootstrappingLending(
                        book,
                        readerDetails,
                        LocalDate.now().getYear(),
                        999,
                        LocalDate.of(LocalDate.now().getYear(), 1, 1),
                        LocalDate.of(LocalDate.now().getYear(), 1, 11),
                        15,
                        300);
        lendingRepository.save(lending);
    }

    @Test
    public void testSave() {
        Lending newLending = new Lending(book, readerDetails, 2, LocalDate.now().plusDays(14), 50);
        Lending savedLending = lendingRepository.save(newLending);
        assertThat(savedLending).isNotNull();
        assertThat(savedLending.getLendingNumber()).isEqualTo(newLending.getLendingNumber());
        lendingRepository.delete(savedLending);
    }

    @Test
    public void testFindByLendingNumber() {
        String ln = lending.getLendingNumber();
        Optional<Lending> found = lendingRepository.findByLendingNumber(ln);
        assertThat(found).isPresent();
        assertThat(found.get().getLendingNumber()).isEqualTo(ln);
    }

    @Test
    public void testListByReaderNumberAndIsbn() {
        List<Lending> lendings =
                lendingRepository.listByReaderNumberAndIsbn(
                        lending.getReaderNumber(), lending.getIsbn());
        assertThat(lendings).isNotEmpty();
        assertThat(lendings).contains(lending);
    }

    @Test
    public void testNextLendingSequenceIsIncreasing() {
        int first = lendingRepository.nextLendingSequence();
        assertThat(lendingRepository.nextLendingSequence()).isEqualTo(first + 1);
    }

    @Test
    public void testListOutstandingByReaderNumber() {
        var lending2 =
                Lending.newBootstrappingLending(
                        book, readerDetails, 2024, 998, LocalDate.of(2024, 5, 31), null, 15, 300);
        lendingRepository.save(lending2);
        List<Lending> outstandingLendings =
                lendingRepository.listOutstandingByReaderNumber(lending.getReaderNumber());
        assertThat(outstandingLendings).contains(lending2);
    }

    @Test
    public void testGetAverageDuration() {
        double lendingDuration1 =
                ChronoUnit.DAYS.between(lending.getStartDate(), lending.getReturnedDate());
        Double averageDuration = lendingRepository.getAverageDuration();
        assertNotNull(averageDuration);
        assertEquals(lendingDuration1, lendingRepository.getAverageDuration(), 0.001);

        var lending2 =
                lendingRepository.save(
                        Lending.newBootstrappingLending(
                                book,
                                readerDetails,
                                2024,
                                998,
                                LocalDate.of(2024, 2, 1),
                                LocalDate.of(2024, 4, 4),
                                15,
                                300));
        double lendingDuration2 =
                ChronoUnit.DAYS.between(lending2.getStartDate(), lending2.getReturnedDate());
        double expectedAvg = (lendingDuration1 + lendingDuration2) / 2;
        assertEquals(expectedAvg, lendingRepository.getAverageDuration(), 0.001);

        var lending3 =
                lendingRepository.save(
                        Lending.newBootstrappingLending(
                                book,
                                readerDetails,
                                2024,
                                997,
                                LocalDate.of(2024, 3, 1),
                                LocalDate.of(2024, 4, 25),
                                15,
                                300));
        double lendingDuration3 =
                ChronoUnit.DAYS.between(lending3.getStartDate(), lending3.getReturnedDate());
        expectedAvg = (lendingDuration1 + lendingDuration2 + lendingDuration3) / 3;
        assertEquals(expectedAvg, lendingRepository.getAverageDuration(), 0.001);
    }

    @Test
    public void testGetOverdue() {
        var returnedLateLending =
                lendingRepository.save(
                        Lending.newBootstrappingLending(
                                book,
                                readerDetails,
                                2024,
                                998,
                                LocalDate.of(2024, 1, 1),
                                LocalDate.of(2024, 2, 1),
                                15,
                                300));
        var notReturnedLending =
                lendingRepository.save(
                        Lending.newBootstrappingLending(
                                book,
                                readerDetails,
                                2024,
                                997,
                                LocalDate.of(2024, 3, 1),
                                null,
                                15,
                                300));
        var notReturnedAndNotOverdueLending =
                lendingRepository.save(
                        Lending.newBootstrappingLending(
                                book,
                                readerDetails,
                                2024,
                                996,
                                LocalDate.of(
                                        LocalDate.now().getYear(),
                                        LocalDate.now().getMonth(),
                                        LocalDate.now().getDayOfMonth()),
                                null,
                                15,
                                300));
        Page page = new Page(1, 10);
        List<Lending> overdueLendings = lendingRepository.getOverdue(page);
        assertThat(overdueLendings).doesNotContain(returnedLateLending);
        assertThat(overdueLendings).contains(notReturnedLending);
        assertThat(overdueLendings).doesNotContain(notReturnedAndNotOverdueLending);
    }
}
