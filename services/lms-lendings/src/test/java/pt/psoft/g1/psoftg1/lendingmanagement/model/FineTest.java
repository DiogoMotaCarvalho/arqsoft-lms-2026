package pt.psoft.g1.psoftg1.lendingmanagement.model;

import static org.junit.jupiter.api.Assertions.*;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.CopyReplica;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.CopyStatus;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.MembershipStatus;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.ReaderReplica;

class FineTest {
    private final CopyReplica book =
            new CopyReplica(
                    "9782826012092-1", "9782826012092", "O Inspetor Max", CopyStatus.AVAILABLE);
    private final ReaderReplica readerDetails =
            new ReaderReplica("2026/1", "manuel@gmail.com", "919191919", MembershipStatus.ACTIVE);

    private Lending lending(int daysAgo, LocalDate returned, int finePerDay) {
        return Lending.newBootstrappingLending(
                book,
                readerDetails,
                2024,
                1,
                LocalDate.now().minusDays(daysAgo),
                returned,
                10,
                finePerDay);
    }

    @Test
    void ensureFineCannotBeCreatedForLendingThatIsNotOverdue() {
        assertThrows(IllegalArgumentException.class, () -> new Fine(lending(5, null, 200)));
    }

    @Test
    void ensureFineCannotBeCreatedForLendingReturnedOnTime() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new Fine(lending(30, LocalDate.now().minusDays(25), 200)));
    }

    @Test
    void ensureFineCannotBeCreatedOnTheLimitDate() {
        assertThrows(IllegalArgumentException.class, () -> new Fine(lending(10, null, 200)));
    }

    @Test
    void ensureFineCannotBeCreatedForLendingReturnedOnTheLimitDate() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new Fine(lending(30, LocalDate.now().minusDays(20), 200)));
    }

    @Test
    void ensureFineStartsTheDayAfterTheLimitDate() {
        assertEquals(200, new Fine(lending(11, null, 200)).getCentsValue());
    }

    @Test
    void ensureFineValueIsDaysDelayedTimesValuePerDay() {
        Lending overdue = lending(13, null, 150);

        Fine fine = new Fine(overdue);

        assertEquals(150, fine.getFineValuePerDayInCents());
        assertEquals(3 * 150, fine.getCentsValue());
        assertSame(overdue, fine.getLending());
    }

    @Test
    void ensureFineUsesReturnedDateForReturnedLateLending() {
        Fine fine = new Fine(lending(30, LocalDate.now().minusDays(15), 100));

        assertEquals(5 * 100, fine.getCentsValue());
    }
}
