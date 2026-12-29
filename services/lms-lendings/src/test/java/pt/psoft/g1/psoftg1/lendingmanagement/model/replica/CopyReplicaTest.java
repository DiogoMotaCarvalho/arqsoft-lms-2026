package pt.psoft.g1.psoftg1.lendingmanagement.model.replica;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CopyReplicaTest {

    @Test
    void ensureAllFieldsAreRequired() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new CopyReplica(null, "9782826012092", "Title", CopyStatus.AVAILABLE));
        assertThrows(
                IllegalArgumentException.class,
                () -> new CopyReplica("9782826012092-1", "9782826012092", "Title", null));
    }

    @Test
    void ensureAvailableCopyCanBeLent() {
        CopyReplica copy = available();

        copy.markLent();

        assertTrue(copy.isLent());
        assertFalse(copy.isAvailable());
    }

    @Test
    void ensureLentCopyCannotBeLentAgain() {
        CopyReplica copy = available();
        copy.markLent();

        assertThrows(IllegalStateException.class, copy::markLent);
    }

    @Test
    void ensureLentCopyBecomesAvailableWhenReturned() {
        CopyReplica copy = available();
        copy.markLent();

        copy.markReturned();

        assertEquals(CopyStatus.AVAILABLE, copy.getStatus());
    }

    @Test
    void ensureLostCopyIsNotAvailable() {
        CopyReplica copy =
                new CopyReplica("9782826012092-1", "9782826012092", "Title", CopyStatus.LOST);

        assertFalse(copy.isAvailable());
        assertThrows(IllegalStateException.class, copy::markLent);
    }

    private static CopyReplica available() {
        return new CopyReplica("9782826012092-1", "9782826012092", "Title", CopyStatus.AVAILABLE);
    }
}
