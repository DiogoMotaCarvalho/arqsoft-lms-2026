package pt.psoft.g1.psoftg1.lendingmanagement.infrastructure.messaging;

import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import pt.psoft.g1.psoftg1.lendingmanagement.model.events.LendingEvent;
import pt.psoft.g1.psoftg1.lendingmanagement.model.events.LendingEventType;
import pt.psoft.g1.psoftg1.shared.messaging.Outbox;

@Component
@RequiredArgsConstructor
public class LendingEventsOutboxWriter {

    private static final String ROUTING_KEY_PREFIX = "lendings.lending.";

    private final Outbox outbox;

    @EventListener
    public void on(LendingEvent event) {
        outbox.publishEvent(
                ROUTING_KEY_PREFIX + event.getType().name().toLowerCase(Locale.ROOT),
                messageType(event.getType()),
                LendingPayload.from(event));
    }

    private static String messageType(LendingEventType type) {
        return switch (type) {
            case CREATED -> "LendingCreated";
            case RENEWED -> "LendingRenewed";
            case RETURNED -> "LendingReturned";
            case OVERDUE -> "LendingOverdue";
        };
    }
}
