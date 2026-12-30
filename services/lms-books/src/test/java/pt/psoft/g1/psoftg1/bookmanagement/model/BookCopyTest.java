package pt.psoft.g1.psoftg1.bookmanagement.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class BookCopyTest {

    private static final String ISBN = "9782826012092";

    @Test
    void ensureNewCopyIsAvailable() {
        BookCopy copy = new BookCopy(ISBN, 1);

        assertEquals(CopyStatus.AVAILABLE, copy.getStatus());
    }

    @Test
    void ensureCopyIdIsDerivedFromIsbnAndSequence() {
        BookCopy copy = new BookCopy(ISBN, 3);

        assertEquals("9782826012092-3", copy.getCopyId());
        assertEquals(ISBN, copy.getIsbn());
    }

    @Test
    void ensureIsbnMustBeValid() {
        assertThrows(IllegalArgumentException.class, () -> new BookCopy("123", 1));
    }

    @Test
    void ensureSequenceMustBePositive() {
        assertThrows(IllegalArgumentException.class, () -> new BookCopy(ISBN, 0));
    }

    @Test
    void ensureLentCopyCanBeMarkedLost() {
        BookCopy copy = new BookCopy(ISBN, 1);
        copy.lendFor("2026/1");

        copy.markLost();

        assertEquals(CopyStatus.LOST, copy.getStatus());
    }

    @Test
    void ensureAvailableCopyCanBeMarkedLost() {
        BookCopy copy = new BookCopy(ISBN, 1);

        copy.markLost();

        assertEquals(CopyStatus.LOST, copy.getStatus());
    }

    @Test
    void ensureLostCopyCannotBeMarkedLostAgain() {
        BookCopy copy = new BookCopy(ISBN, 1);
        copy.markLost();

        assertThrows(IllegalStateException.class, copy::markLost);
    }

    @Test
    void ensureLostCopyCanBeRestoredAsLent() {
        BookCopy copy = new BookCopy(ISBN, 1);
        copy.lendFor("2026/1");
        copy.markLost();

        copy.restoreLost();

        assertEquals(CopyStatus.LENT, copy.getStatus());
    }

    @Test
    void ensureOnlyALostCopyCanBeRestored() {
        BookCopy copy = new BookCopy(ISBN, 1);

        assertThrows(IllegalStateException.class, copy::restoreLost);
        assertEquals(CopyStatus.AVAILABLE, copy.getStatus());
    }

    @Test
    void ensureLendingEventsInOrderLendAndReturnTheCopy() {
        BookCopy copy = new BookCopy(ISBN, 1);

        copy.lendFor("2026/1");
        assertEquals(CopyStatus.LENT, copy.getStatus());
        copy.giveBackFrom("2026/1");

        assertEquals(CopyStatus.AVAILABLE, copy.getStatus());
    }

    @Test
    void ensureCreationArrivingAfterItsReturnLeavesTheCopyAvailable() {
        BookCopy copy = new BookCopy(ISBN, 1);

        copy.giveBackFrom("2026/7");
        copy.lendFor("2026/7");

        assertEquals(CopyStatus.AVAILABLE, copy.getStatus());
    }

    @Test
    void ensureReturnOfAnOlderLendingDoesNotFreeTheCopy() {
        BookCopy copy = new BookCopy(ISBN, 1);
        copy.lendFor("2026/8");

        copy.giveBackFrom("2026/7");

        assertEquals(CopyStatus.LENT, copy.getStatus());
    }

    @Test
    void ensureCreationOfAnOlderLendingDoesNotLendTheCopy() {
        BookCopy copy = new BookCopy(ISBN, 1);
        copy.lendFor("2026/8");
        copy.giveBackFrom("2026/8");

        copy.lendFor("2026/7");

        assertEquals(CopyStatus.AVAILABLE, copy.getStatus());
    }

    @Test
    void ensureLendingsAreOrderedByYearThenSequence() {
        BookCopy copy = new BookCopy(ISBN, 1);
        copy.lendFor("2025/900");
        copy.giveBackFrom("2025/900");

        copy.lendFor("2026/10");

        assertEquals(CopyStatus.LENT, copy.getStatus());
    }

    @Test
    void ensureNewerLendingKeepsALentCopyLent() {
        BookCopy copy = new BookCopy(ISBN, 1);
        copy.lendFor("2026/1");

        copy.lendFor("2026/2");
        copy.giveBackFrom("2026/1");

        assertEquals(CopyStatus.LENT, copy.getStatus());
    }

    @Test
    void ensureLostCopyCannotBeLentByALendingEvent() {
        BookCopy copy = new BookCopy(ISBN, 1);
        copy.markLost();

        assertThrows(IllegalStateException.class, () -> copy.lendFor("2026/1"));
    }

    @Test
    void ensureOnlyALostCopyIsLost() {
        BookCopy copy = new BookCopy(ISBN, 1);

        assertFalse(copy.isLost());
        copy.markLost();
        assertTrue(copy.isLost());
    }
}
