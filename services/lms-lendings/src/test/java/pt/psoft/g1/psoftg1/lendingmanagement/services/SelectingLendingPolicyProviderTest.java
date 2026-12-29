package pt.psoft.g1.psoftg1.lendingmanagement.services;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import pt.psoft.g1.psoftg1.lendingmanagement.model.Lending;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.CopyReplica;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.CopyStatus;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.MembershipStatus;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.ReaderReplica;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.InMemoryLendingRepository;

class SelectingLendingPolicyProviderTest {
    private static final LocalDate TODAY = LocalDate.now();
    private static final LocalDate HISTORY_START =
            TODAY.minusMonths(LendingPolicyFixtures.HISTORY_MONTHS);
    private static final int DURATION = LendingPolicyFixtures.STANDARD_DURATION;

    private final InMemoryLendingRepository lendingRepository = new InMemoryLendingRepository();
    private final SelectingLendingPolicyProvider provider =
            new SelectingLendingPolicyProvider(lendingRepository, LendingPolicyFixtures.factory());

    private final CopyReplica book =
            new CopyReplica(
                    "9782826012092-1", "9782826012092", "O Inspetor Max", CopyStatus.AVAILABLE);
    private final ReaderReplica reader = reader(1, "manuel@gmail.com");
    private int sequence;

    private static ReaderReplica reader(int number, String username) {
        return new ReaderReplica(
                TODAY.getYear() + "/" + number, username, "919191919", MembershipStatus.ACTIVE);
    }

    private void returnedOnTime(ReaderReplica owner, LocalDate returnedDate) {
        save(owner, returnedDate.minusDays(DURATION - 1), returnedDate);
    }

    private void returnedLate(ReaderReplica owner, LocalDate returnedDate) {
        save(owner, returnedDate.minusDays(DURATION + 5), returnedDate);
    }

    private void save(ReaderReplica owner, LocalDate startDate, LocalDate returnedDate) {
        lendingRepository.save(
                Lending.newBootstrappingLending(
                        book,
                        owner,
                        TODAY.getYear(),
                        ++sequence,
                        startDate,
                        returnedDate,
                        DURATION,
                        200));
    }

    private void recentOnTimeReturns(ReaderReplica owner, int count) {
        for (int i = 0; i < count; i++) {
            returnedOnTime(owner, TODAY.minusDays(10 + i));
        }
    }

    private String policyName() {
        return provider.policyFor(reader.getReaderNumber()).name();
    }

    @Test
    void ensureReaderWithGoodRecentHistoryGetsAdaptivePolicy() {
        recentOnTimeReturns(reader, LendingPolicyFixtures.MIN_COMPLETED);

        assertEquals("adaptive", policyName());
    }

    @Test
    void ensureReaderWithTooFewCompletedLendingsGetsStandardPolicy() {
        recentOnTimeReturns(reader, LendingPolicyFixtures.MIN_COMPLETED - 1);

        assertEquals("standard", policyName());
    }

    @Test
    void ensureReaderWithTooManyLateReturnsGetsStandardPolicy() {
        recentOnTimeReturns(reader, 3);
        returnedLate(reader, TODAY.minusDays(20));
        returnedLate(reader, TODAY.minusDays(30));

        assertEquals("standard", policyName());
    }

    @Test
    void ensureReaderWithAnOverdueLendingGetsStandardPolicy() {
        recentOnTimeReturns(reader, LendingPolicyFixtures.MIN_COMPLETED);
        save(reader, TODAY.minusDays(DURATION + 3), null);

        assertEquals("standard", policyName());
    }

    @Test
    void ensureOutstandingLendingWithinLimitDoesNotBlockAdaptivePolicy() {
        recentOnTimeReturns(reader, LendingPolicyFixtures.MIN_COMPLETED);
        save(reader, TODAY.minusDays(2), null);

        assertEquals("adaptive", policyName());
    }

    @Test
    void ensureLendingReturnedAtStartOfHistoryPeriodCounts() {
        recentOnTimeReturns(reader, LendingPolicyFixtures.MIN_COMPLETED - 1);
        returnedOnTime(reader, HISTORY_START);

        assertEquals("adaptive", policyName());
    }

    @Test
    void ensureLendingReturnedBeforeHistoryPeriodIsIgnored() {
        recentOnTimeReturns(reader, LendingPolicyFixtures.MIN_COMPLETED - 1);
        returnedOnTime(reader, HISTORY_START.minusDays(1));

        assertEquals("standard", policyName());
    }

    @Test
    void ensureOtherReadersHistoryIsIgnored() {
        recentOnTimeReturns(reader(2, "joao@gmail.com"), LendingPolicyFixtures.MIN_COMPLETED);

        assertEquals("standard", policyName());
    }

    @Test
    void ensureMissingReaderGetsStandardPolicy() {
        assertEquals("standard", provider.policyFor(null).name());
    }
}
