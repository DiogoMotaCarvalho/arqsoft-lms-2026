package pt.psoft.g1.psoftg1.lendingmanagement.services;

import static org.junit.jupiter.api.Assertions.*;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.hibernate.StaleObjectStateException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import pt.psoft.g1.psoftg1.exceptions.LendingForbiddenException;
import pt.psoft.g1.psoftg1.exceptions.NotFoundException;
import pt.psoft.g1.psoftg1.lendingmanagement.model.Fine;
import pt.psoft.g1.psoftg1.lendingmanagement.model.Lending;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.CopyReplica;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.CopyStatus;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.MembershipStatus;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.ReaderReplica;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.InMemoryCopyReplicaRepository;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.InMemoryFineRepository;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.InMemoryLendingRepository;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.InMemoryReaderReplicaRepository;

class LendingServiceImplTest {
    private static final int LENDING_DURATION = LendingPolicyFixtures.STANDARD_DURATION;
    private static final int FINE_PER_DAY = 200;
    private static final LocalDate TODAY = LocalDate.now();
    private static final String ISBN = "9782826012092";

    private final InMemoryLendingRepository lendingRepository = new InMemoryLendingRepository();
    private final InMemoryFineRepository fineRepository = new InMemoryFineRepository();
    private final InMemoryCopyReplicaRepository copyRepository =
            new InMemoryCopyReplicaRepository();
    private final InMemoryReaderReplicaRepository readerRepository =
            new InMemoryReaderReplicaRepository();
    private final List<Object> publishedEvents = new ArrayList<>();

    private final LendingServiceImpl service =
            new LendingServiceImpl(
                    lendingRepository,
                    fineRepository,
                    copyRepository,
                    readerRepository,
                    new SelectingLendingPolicyProvider(
                            lendingRepository, LendingPolicyFixtures.factory()),
                    publishedEvents::add);

    private CopyReplica book;
    private ReaderReplica reader;
    private String readerNumber;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "fineValuePerDayInCents", FINE_PER_DAY);

        book =
                copyRepository.save(
                        new CopyReplica(ISBN + "-1", ISBN, "O Inspetor Max", CopyStatus.AVAILABLE));
        reader =
                readerRepository.save(
                        new ReaderReplica(
                                TODAY.getYear() + "/1",
                                "manuel@gmail.com",
                                "919191919",
                                MembershipStatus.ACTIVE));
        readerNumber = reader.getReaderNumber();
    }

    private Lending existingLending(int seq, int startedDaysAgo, LocalDate returnedDate) {
        return lendingRepository.save(
                Lending.newBootstrappingLending(
                        book,
                        reader,
                        TODAY.getYear(),
                        seq,
                        TODAY.minusDays(startedDaysAgo),
                        returnedDate,
                        LENDING_DURATION,
                        FINE_PER_DAY));
    }

    private Lending lend() {
        return service.create(new CreateLendingRequest(ISBN, readerNumber));
    }

    @Test
    void ensureReaderCanBorrowABook() {
        Lending lending = lend();

        assertEquals(book.getCopyId(), lending.getCopyId());
        assertEquals(readerNumber, lending.getReaderNumber());
        assertEquals(CopyStatus.LENT, book.getStatus());
        assertEquals(TODAY.plusDays(LENDING_DURATION), lending.getLimitDate());
        assertEquals(FINE_PER_DAY, lending.getFineValuePerDayInCents());
        assertEquals(List.of(lending), lendingRepository.findAll());
    }

    @Test
    void ensureLendingNumberFollowsTheYearlySequence() {
        existingLending(1, 2, TODAY);
        existingLending(2, 1, TODAY);

        assertEquals(TODAY.getYear() + "/3", lend().getLendingNumber());
    }

    @Test
    void ensureReaderWithTwoOutstandingBooksCanBorrowAThird() {
        existingLending(1, 1, null);
        existingLending(2, 1, null);

        assertDoesNotThrow(this::lend);
    }

    @Test
    void ensureReaderCannotHaveMoreThanThreeOutstandingBooks() {
        existingLending(1, 1, null);
        existingLending(2, 1, null);
        existingLending(3, 1, null);

        assertThrows(LendingForbiddenException.class, this::lend);
        assertEquals(3, lendingRepository.findAll().size());
    }

    @Test
    void ensureReturnedBooksDoNotCountAsOutstanding() {
        existingLending(1, 1, TODAY);
        existingLending(2, 1, TODAY);
        existingLending(3, 1, TODAY);

        assertDoesNotThrow(this::lend);
    }

    @Test
    void ensureReaderWithOverdueBookCannotBorrow() {
        existingLending(1, LENDING_DURATION + 1, null);

        assertThrows(LendingForbiddenException.class, this::lend);
    }

    @Test
    void ensureBookReturnedLateInThePastDoesNotBlockNewLendings() {
        existingLending(1, 40, TODAY.minusDays(10));

        assertDoesNotThrow(this::lend);
    }

    @Test
    void ensureCannotBorrowUnknownBook() {
        CreateLendingRequest request = new CreateLendingRequest("8175257660", readerNumber);

        assertThrows(NotFoundException.class, () -> service.create(request));
    }

    @Test
    void ensureUnknownReaderCannotBorrow() {
        CreateLendingRequest request = new CreateLendingRequest(ISBN, "2024/999");

        assertThrows(NotFoundException.class, () -> service.create(request));
    }

    @Test
    void ensureReturningOnTimeDoesNotCreateFine() {
        Lending lending = existingLending(1, 5, null);

        service.setReturned(lending.getLendingNumber(), new SetLendingReturnedRequest("Bom"), 0);

        assertEquals(TODAY, lending.getReturnedDate());
        assertFalse(fineRepository.findAll().iterator().hasNext());
    }

    @Test
    void ensureReturningLateCreatesFineForEachDayOfDelay() {
        Lending lending = existingLending(1, LENDING_DURATION + 4, null);

        service.setReturned(lending.getLendingNumber(), new SetLendingReturnedRequest(null), 0);

        Optional<Fine> fine = fineRepository.findByLendingNumber(lending.getLendingNumber());
        assertTrue(fine.isPresent());
        assertEquals(4 * FINE_PER_DAY, fine.get().getCentsValue());
    }

    @Test
    void ensureCannotReturnUnknownLending() {
        SetLendingReturnedRequest request = new SetLendingReturnedRequest(null);

        assertThrows(NotFoundException.class, () -> service.setReturned("2024/999", request, 0));
    }

    @Test
    void ensureCannotReturnWithStaleVersion() {
        Lending lending = existingLending(1, 1, null);
        SetLendingReturnedRequest request = new SetLendingReturnedRequest(null);

        assertThrows(
                StaleObjectStateException.class,
                () -> service.setReturned(lending.getLendingNumber(), request, 7));
        assertNull(lending.getReturnedDate());
    }

    @Test
    void ensureListingCanBeFilteredByReturnedState() {
        Lending returned = existingLending(1, 5, TODAY);
        Lending outstanding = existingLending(2, 1, null);

        assertEquals(
                List.of(returned),
                service.listByReaderNumberAndIsbn(readerNumber, ISBN, Optional.of(true)));
        assertEquals(
                List.of(outstanding),
                service.listByReaderNumberAndIsbn(readerNumber, ISBN, Optional.of(false)));
        assertEquals(
                List.of(returned, outstanding),
                service.listByReaderNumberAndIsbn(readerNumber, ISBN, Optional.empty()));
    }

    @Test
    void ensureSearchRejectsInvalidDates() {
        SearchLendingQuery query = new SearchLendingQuery("", "", null, "01-01-2024", null);

        assertThrows(IllegalArgumentException.class, () -> service.searchLendings(null, query));
    }

    @Test
    void ensureLendingMarksTheCopyAsLent() {
        lend();

        assertEquals(CopyStatus.LENT, book.getStatus());
    }

    @Test
    void ensureNoCopyAvailableForbidsTheLending() {
        lend();

        assertThrows(LendingForbiddenException.class, this::lend);
    }

    @Test
    void ensureClosedMembershipCannotBorrow() {
        readerRepository.save(
                new ReaderReplica(
                        TODAY.getYear() + "/2",
                        "closed@gmail.com",
                        "929292929",
                        MembershipStatus.CLOSED));

        assertThrows(
                LendingForbiddenException.class,
                () -> service.create(new CreateLendingRequest(ISBN, TODAY.getYear() + "/2")));
    }

    @Test
    void ensureSuspendedReaderCannotBorrow() {
        reader.suspendLending();

        assertThrows(LendingForbiddenException.class, this::lend);
    }

    @Test
    void ensureReturningMakesTheCopyAvailableAgain() {
        Lending lending = lend();

        service.setReturned(lending.getLendingNumber(), new SetLendingReturnedRequest(null), 0);

        assertEquals(CopyStatus.AVAILABLE, book.getStatus());
    }
}
