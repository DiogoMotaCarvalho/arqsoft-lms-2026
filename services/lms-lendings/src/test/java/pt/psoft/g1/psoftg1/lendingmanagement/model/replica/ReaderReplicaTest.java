package pt.psoft.g1.psoftg1.lendingmanagement.model.replica;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class ReaderReplicaTest {

    @Test
    void ensureActiveReaderCanBorrow() {
        assertTrue(reader(MembershipStatus.ACTIVE).canBorrow());
    }

    @ParameterizedTest
    @EnumSource(
            value = MembershipStatus.class,
            names = {"CLOSED", "BLOCKED"})
    void ensureInactiveReaderCannotBorrow(MembershipStatus status) {
        assertFalse(reader(status).canBorrow());
    }

    @Test
    void ensureReaderNumberIsRequired() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new ReaderReplica(null, "manuel@gmail.com", null, MembershipStatus.ACTIVE));
    }

    @Test
    void ensureNewerSourceStateReplacesTheReplicaState() {
        ReaderReplica reader = reader(MembershipStatus.ACTIVE);

        reader.refresh("joana@gmail.com", "929292929", MembershipStatus.BLOCKED, 1L);

        assertEquals("joana@gmail.com", reader.getUserId());
        assertEquals("929292929", reader.getPhoneNumber());
        assertEquals(MembershipStatus.BLOCKED, reader.getStatus());
        assertEquals(1L, reader.getSourceVersion());
    }

    @Test
    void ensureOlderSourceStateIsIgnored() {
        ReaderReplica reader = reader(MembershipStatus.ACTIVE);
        reader.refresh("manuel@gmail.com", "919191919", MembershipStatus.CLOSED, 2L);

        reader.refresh("other@gmail.com", "939393939", MembershipStatus.ACTIVE, 1L);

        assertEquals(MembershipStatus.CLOSED, reader.getStatus());
        assertEquals("manuel@gmail.com", reader.getUserId());
        assertEquals("919191919", reader.getPhoneNumber());
    }

    @Test
    void ensureFirstSourceStateIsAppliedToASeededReplica() {
        ReaderReplica reader = reader(MembershipStatus.ACTIVE);
        reader.refresh("manuel@gmail.com", "919191919", MembershipStatus.CLOSED, 0L);

        assertEquals(MembershipStatus.CLOSED, reader.getStatus());
    }

    @Test
    void ensureSourceStateWithTheSameVersionIsApplied() {
        ReaderReplica reader = reader(MembershipStatus.ACTIVE);
        reader.refresh("manuel@gmail.com", "919191919", MembershipStatus.CLOSED, 2L);

        reader.refresh("manuel@gmail.com", "919191919", MembershipStatus.BLOCKED, 2L);

        assertEquals(MembershipStatus.BLOCKED, reader.getStatus());
    }

    @Test
    void ensureReplicaCreatedFromTheSourceKeepsItsVersion() {
        ReaderReplica reader =
                new ReaderReplica("2026/2", "joana@gmail.com", null, MembershipStatus.ACTIVE, 5L);

        assertEquals(5L, reader.getSourceVersion());
    }

    @Test
    void ensureSuspendedReaderCannotBorrow() {
        ReaderReplica reader = reader(MembershipStatus.ACTIVE);

        reader.suspendLending();

        assertTrue(reader.isLendingSuspended());
        assertFalse(reader.canBorrow());
    }

    @Test
    void ensureResumedReaderCanBorrowAgain() {
        ReaderReplica reader = reader(MembershipStatus.ACTIVE);
        reader.suspendLending();

        reader.resumeLending();

        assertFalse(reader.isLendingSuspended());
        assertTrue(reader.canBorrow());
    }

    @Test
    void ensureSourceStateKeepsTheSuspension() {
        ReaderReplica reader = reader(MembershipStatus.ACTIVE);
        reader.suspendLending();

        reader.refresh("manuel@gmail.com", "919191919", MembershipStatus.ACTIVE, 3L);

        assertTrue(reader.isLendingSuspended());
    }

    private static ReaderReplica reader(MembershipStatus status) {
        return new ReaderReplica("2026/1", "manuel@gmail.com", "919191919", status);
    }
}
