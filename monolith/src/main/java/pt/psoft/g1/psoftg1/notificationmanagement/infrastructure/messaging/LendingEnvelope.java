package pt.psoft.g1.psoftg1.notificationmanagement.infrastructure.messaging;

import java.time.Instant;
import java.time.LocalDate;

public record LendingEnvelope(
    String messageId,
    String correlationId,
    String type,
    int version,
    Instant occurredAt,
    Payload payload) {

  public record Payload(
      String lendingNumber,
      String readerNumber,
      String email,
      String phone,
      LocalDate startDate,
      LocalDate limitDate,
      LocalDate returnedDate) {}
}
