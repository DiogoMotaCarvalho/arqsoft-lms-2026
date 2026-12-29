package pt.psoft.g1.psoftg1.shared.messaging;

import java.time.Instant;
import tools.jackson.databind.JsonNode;

public record MessageEnvelope(
        String messageId,
        String correlationId,
        String type,
        int version,
        Instant occurredAt,
        JsonNode payload) {

    public static final int CURRENT_VERSION = 1;
}
