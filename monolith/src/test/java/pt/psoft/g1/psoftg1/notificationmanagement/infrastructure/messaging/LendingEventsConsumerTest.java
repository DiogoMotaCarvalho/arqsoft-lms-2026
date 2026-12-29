package pt.psoft.g1.psoftg1.notificationmanagement.infrastructure.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import pt.psoft.g1.psoftg1.lendingmanagement.model.events.LendingEvent;
import pt.psoft.g1.psoftg1.lendingmanagement.model.events.LendingEventType;
import pt.psoft.g1.psoftg1.notificationmanagement.model.Notification;
import pt.psoft.g1.psoftg1.notificationmanagement.services.NotificationRenderer;
import pt.psoft.g1.psoftg1.notificationmanagement.services.Notifier;

@ExtendWith(MockitoExtension.class)
class LendingEventsConsumerTest {

  private static final Instant NOW = Instant.parse("2026-12-29T10:15:30Z");

  @Mock private NotificationRenderer renderer;

  @Mock private Notifier notifier;

  @Mock private ProcessedMessageRepository processedMessageRepository;

  @Spy
  private ObjectMapper objectMapper = JsonMapper.builder().addModule(new JavaTimeModule()).build();

  @Spy private Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

  @InjectMocks private LendingEventsConsumer consumer;

  @Captor private ArgumentCaptor<LendingEvent> event;

  @Test
  void ensureLendingCreatedIsRenderedAndNotified() {
    Notification notification = org.mockito.Mockito.mock(Notification.class);
    when(processedMessageRepository.existsById("m-1")).thenReturn(false);
    when(renderer.render(any(LendingEvent.class))).thenReturn(notification);

    consumer.onMessage(message("m-1", "LendingCreated"));

    verify(renderer).render(event.capture());
    verify(notifier).notify(notification);
    verify(processedMessageRepository).save(any(ProcessedMessage.class));
    assertThat(event.getValue().getType()).isEqualTo(LendingEventType.CREATED);
    assertThat(event.getValue().getLendingNumber()).isEqualTo("2026/5");
    assertThat(event.getValue().getEmail()).isEqualTo("manuel@gmail.com");
    assertThat(event.getValue().getLimitDate()).isEqualTo(LocalDate.of(2026, 12, 16));
  }

  @Test
  void ensureRedeliveredEventIsNotNotifiedAgain() {
    when(processedMessageRepository.existsById("m-1")).thenReturn(true);

    consumer.onMessage(message("m-1", "LendingCreated"));

    verify(notifier, never()).notify(any());
  }

  @Test
  void ensureEachLendingTypeMapsToItsEventType() {
    when(processedMessageRepository.existsById(any())).thenReturn(false);

    consumer.onMessage(message("m-2", "LendingRenewed"));
    consumer.onMessage(message("m-3", "LendingReturned"));
    consumer.onMessage(message("m-4", "LendingOverdue"));

    verify(renderer, org.mockito.Mockito.times(3)).render(event.capture());
    assertThat(event.getAllValues())
        .extracting(LendingEvent::getType)
        .containsExactly(
            LendingEventType.RENEWED, LendingEventType.RETURNED, LendingEventType.OVERDUE);
  }

  private static Message message(String messageId, String type) {
    String body =
        "{\"messageId\":\""
            + messageId
            + "\",\"correlationId\":\""
            + messageId
            + "\",\"type\":\""
            + type
            + "\",\"version\":1,\"occurredAt\":\"2026-12-01T10:00:00Z\",\"payload\":{"
            + "\"lendingNumber\":\"2026/5\",\"copyId\":\"9782826012092-1\","
            + "\"isbn\":\"9782826012092\",\"readerNumber\":\"2026/1\","
            + "\"email\":\"manuel@gmail.com\",\"phone\":\"919191919\","
            + "\"startDate\":\"2026-12-01\",\"limitDate\":\"2026-12-16\",\"returnedDate\":null}}";
    return new Message(body.getBytes(StandardCharsets.UTF_8), new MessageProperties());
  }
}
