package pt.psoft.g1.psoftg1.shared.messaging;

public record CommandFailurePayload(String command, String reason) {}
