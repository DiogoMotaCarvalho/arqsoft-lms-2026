package pt.psoft.g1.psoftg1.lendingmanagement.infrastructure.messaging;

public record ReaderPayload(
        String readerNumber, String userId, String phoneNumber, String status, long version) {}
