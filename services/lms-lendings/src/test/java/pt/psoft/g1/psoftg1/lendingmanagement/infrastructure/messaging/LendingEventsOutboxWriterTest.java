package pt.psoft.g1.psoftg1.lendingmanagement.infrastructure.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pt.psoft.g1.psoftg1.lendingmanagement.model.events.LendingEvent;
import pt.psoft.g1.psoftg1.lendingmanagement.model.events.LendingEventType;
import pt.psoft.g1.psoftg1.shared.messaging.Outbox;

@ExtendWith(MockitoExtension.class)
class LendingEventsOutboxWriterTest {

    private static final LocalDate START = LocalDate.of(2026, 12, 1);

    @Mock private Outbox outbox;

    @InjectMocks private LendingEventsOutboxWriter writer;

    @Captor private ArgumentCaptor<LendingPayload> payload;

    @ParameterizedTest
    @CsvSource({
        "CREATED, lendings.lending.created, LendingCreated",
        "RENEWED, lendings.lending.renewed, LendingRenewed",
        "RETURNED, lendings.lending.returned, LendingReturned",
        "OVERDUE, lendings.lending.overdue, LendingOverdue"
    })
    void ensureEachLendingEventGoesToItsRoutingKey(
            LendingEventType type, String routingKey, String messageType) {
        writer.on(event(type));

        verify(outbox).publishEvent(eq(routingKey), eq(messageType), payload.capture());
    }

    @Test
    void ensurePayloadCarriesTheLendingTheCopyAndTheContacts() {
        writer.on(event(LendingEventType.CREATED));

        verify(outbox)
                .publishEvent(
                        eq("lendings.lending.created"), eq("LendingCreated"), payload.capture());
        assertThat(payload.getValue())
                .isEqualTo(
                        new LendingPayload(
                                "2026/5",
                                "9782826012092-1",
                                "9782826012092",
                                "2026/1",
                                "manuel@gmail.com",
                                "919191919",
                                START,
                                START.plusDays(15),
                                null));
    }

    private static LendingEvent event(LendingEventType type) {
        return new LendingEvent(
                type,
                "2026/1",
                "manuel@gmail.com",
                "919191919",
                "2026/5",
                "9782826012092-1",
                "9782826012092",
                START,
                START.plusDays(15),
                null);
    }
}
