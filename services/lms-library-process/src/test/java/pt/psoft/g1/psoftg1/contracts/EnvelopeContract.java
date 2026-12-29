package pt.psoft.g1.psoftg1.contracts;

import au.com.dius.pact.consumer.dsl.DslPart;
import au.com.dius.pact.consumer.dsl.PactDslJsonBody;
import java.util.Map;
import java.util.function.Consumer;

final class EnvelopeContract {

    static final String COMMANDS = "lms.commands";

    static final String REPLIES_KEY = "process.replies";

    private static final String MESSAGE_ID = "0b8f5c3e-6d1a-4f2b-9c7e-2a4d6f8b1c3e";

    private static final String INSTANT = "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z";

    private EnvelopeContract() {}

    static DslPart envelope(String type, Consumer<PactDslJsonBody> payload) {
        PactDslJsonBody body =
                new PactDslJsonBody()
                        .uuid("messageId", MESSAGE_ID)
                        .stringType("correlationId", MESSAGE_ID)
                        .stringValue("type", type)
                        .integerType("version", 1)
                        .stringMatcher("occurredAt", INSTANT, "2026-12-29T10:15:30Z");
        PactDslJsonBody payloadBody = body.object("payload");
        payload.accept(payloadBody);
        return payloadBody.closeObject();
    }

    static Map<String, Object> reply() {
        return Map.of("exchange", COMMANDS, "routingKey", REPLIES_KEY);
    }
}
