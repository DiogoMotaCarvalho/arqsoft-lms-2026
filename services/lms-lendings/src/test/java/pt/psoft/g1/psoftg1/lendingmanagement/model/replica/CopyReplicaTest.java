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

    @Test
    void ensureNewerSourceStateReplacesTheReplicaState() {
        CopyReplica copy = available();

        copy.refresh("New title", CopyStatus.LENT, 1L);

        assertEquals(CopyStatus.LENT, copy.getStatus());
        assertEquals("New title", copy.getTitle());
        assertEquals(1L, copy.getSourceVersion());
    }

    @Test
    void ensureSourceStateWithTheSameVersionIsApplied() {
        CopyReplica copy = available();
        copy.refresh("Title", CopyStatus.LENT, 2L);

        copy.refresh("Title", CopyStatus.AVAILABLE, 2L);

        assertEquals(CopyStatus.AVAILABLE, copy.getStatus());
    }

    @Test
    void ensureOlderSourceStateIsIgnored() {
        CopyReplica copy = available();
        copy.refresh("Title", CopyStatus.LENT, 3L);

        copy.refresh("Old title", CopyStatus.AVAILABLE, 2L);

        assertEquals(CopyStatus.LENT, copy.getStatus());
        assertEquals("Title", copy.getTitle());
        assertEquals(3L, copy.getSourceVersion());
    }

    @Test
    void ensureFirstSourceStateIsAppliedToASeededReplica() {
        CopyReplica copy = available();

        copy.refresh("Title", CopyStatus.LOST, 0L);

        assertEquals(CopyStatus.LOST, copy.getStatus());
    }

    @Test
    void ensureReplicaCreatedFromTheSourceKeepsItsVersion() {
        CopyReplica copy =
                new CopyReplica("9782826012092-1", "9782826012092", "Title", CopyStatus.LENT, 4L);

        assertEquals(4L, copy.getSourceVersion());
        assertTrue(copy.isLent());
    }

    private static CopyReplica available() {
        return new CopyReplica("9782826012092-1", "9782826012092", "Title", CopyStatus.AVAILABLE);
    }
}
