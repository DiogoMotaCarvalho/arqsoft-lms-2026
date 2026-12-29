package pt.psoft.g1.psoftg1.contracts;

import au.com.dius.pact.consumer.dsl.DslPart;
import au.com.dius.pact.consumer.dsl.PactDslJsonBody;
import java.util.Map;
import java.util.function.Consumer;

final class EnvelopeContract {

    static final String EVENTS = "lms.events";

    static final String COMMANDS = "lms.commands";

    static final String REPLIES_KEY = "process.replies";

    static final String SAGA_ID = "5d2c7a1e-3b4f-4e8a-9c6d-1f2e3a4b5c6d";

    private static final String MESSAGE_ID = "0b8f5c3e-6d1a-4f2b-9c7e-2a4d6f8b1c3e";

    private static final String INSTANT = "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z";

    private EnvelopeContract() {}

    static DslPart envelope(String type, Consumer<PactDslJsonBody> payload) {
        return envelope(header(type).stringType("correlationId", MESSAGE_ID), payload);
    }

    static DslPart sagaEnvelope(String type, Consumer<PactDslJsonBody> payload) {
        return envelope(header(type).uuid("correlationId", SAGA_ID), payload);
    }

    static Map<String, Object> route(String exchange, String routingKey) {
        return Map.of("exchange", exchange, "routingKey", routingKey);
    }

    private static PactDslJsonBody header(String type) {
        return new PactDslJsonBody()
                .uuid("messageId", MESSAGE_ID)
                .stringValue("type", type)
                .integerType("version", 1)
                .stringMatcher("occurredAt", INSTANT, "2026-12-29T10:15:30Z");
    }

    private static DslPart envelope(PactDslJsonBody body, Consumer<PactDslJsonBody> payload) {
        PactDslJsonBody payloadBody = body.object("payload");
        payload.accept(payloadBody);
        return payloadBody.closeObject();
    }
}
