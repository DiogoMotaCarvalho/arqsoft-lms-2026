package pt.psoft.g1.psoftg1.lendingmanagement.infrastructure.messaging;

import java.time.LocalDate;
import pt.psoft.g1.psoftg1.lendingmanagement.model.events.LendingEvent;

public record LendingPayload(
        String lendingNumber,
        String copyId,
        String isbn,
        String readerNumber,
        String email,
        String phone,
        LocalDate startDate,
        LocalDate limitDate,
        LocalDate returnedDate) {

    public static LendingPayload from(LendingEvent event) {
        return new LendingPayload(
                event.getLendingNumber(),
                event.getCopyId(),
                event.getIsbn(),
                event.getReaderNumber(),
                event.getEmail(),
                event.getPhone(),
                event.getStartDate(),
                event.getLimitDate(),
                event.getReturnedDate());
    }
}
