package pt.psoft.g1.psoftg1.lendingmanagement.services;

import pt.psoft.g1.psoftg1.lendingmanagement.model.Lending;

public record LostLendingReply(
        String lendingNumber, String copyId, String isbn, String readerNumber) {

    public static LostLendingReply of(Lending lending) {
        return new LostLendingReply(
                lending.getLendingNumber(),
                lending.getCopyId(),
                lending.getIsbn(),
                lending.getReaderNumber());
    }
}
