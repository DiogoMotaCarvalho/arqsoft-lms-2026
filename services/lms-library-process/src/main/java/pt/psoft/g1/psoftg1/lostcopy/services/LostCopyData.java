package pt.psoft.g1.psoftg1.lostcopy.services;

public record LostCopyData(String lendingNumber, String copyId, String isbn, String readerNumber) {

    public static LostCopyData of(String lendingNumber) {
        return new LostCopyData(lendingNumber, null, null, null);
    }

    public LostCopyData withClosedLending(LostCopyData closed) {
        return new LostCopyData(
                lendingNumber, closed.copyId(), closed.isbn(), closed.readerNumber());
    }

    public LendingCommand lending() {
        return new LendingCommand(lendingNumber);
    }

    public CopyCommand copy() {
        return new CopyCommand(copyId);
    }

    public ReaderCommand reader() {
        return new ReaderCommand(readerNumber);
    }
}
