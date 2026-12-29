package pt.psoft.g1.psoftg1.lendingmanagement.infrastructure.messaging;

public record CopyPayload(String copyId, String isbn, String title, String status, long version) {}
