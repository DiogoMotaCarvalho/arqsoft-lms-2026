package pt.psoft.g1.psoftg1.lendingmanagement.model.replica;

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

    private static ReaderReplica reader(MembershipStatus status) {
        return new ReaderReplica("2026/1", "manuel@gmail.com", "919191919", status);
    }
}
