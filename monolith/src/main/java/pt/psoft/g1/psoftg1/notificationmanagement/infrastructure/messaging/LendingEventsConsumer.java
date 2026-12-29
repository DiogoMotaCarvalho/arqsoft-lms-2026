package pt.psoft.g1.psoftg1.notificationmanagement.infrastructure.messaging;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pt.psoft.g1.psoftg1.lendingmanagement.model.events.LendingEvent;
import pt.psoft.g1.psoftg1.lendingmanagement.model.events.LendingEventType;
import pt.psoft.g1.psoftg1.notificationmanagement.services.NotificationRenderer;
import pt.psoft.g1.psoftg1.notificationmanagement.services.Notifier;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "lms.messaging.enabled", havingValue = "true")
public class LendingEventsConsumer {

  public static final String QUEUE = "monolith.notifications";

  private final NotificationRenderer renderer;

  private final Notifier notifier;

  private final ProcessedMessageRepository processedMessageRepository;

  private final ObjectMapper objectMapper;

  private final Clock clock;

  @Transactional
  @RabbitListener(queues = QUEUE)
  public void onMessage(Message message) {
    LendingEnvelope envelope = read(message.getBody());
    if (!processedMessageRepository.existsById(envelope.messageId())) {
      notifier.notify(renderer.render(toEvent(envelope)));
      processedMessageRepository.save(
          new ProcessedMessage(envelope.messageId(), envelope.type(), clock.instant()));
    }
  }

  private LendingEnvelope read(byte[] body) {
    try {
      return objectMapper
          .readerFor(LendingEnvelope.class)
          .without(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
          .readValue(body);
    } catch (IOException e) {
      throw new AmqpRejectAndDontRequeueException("Message is not a lending envelope", e);
    }
  }

  private static LendingEvent toEvent(LendingEnvelope envelope) {
    LendingEnvelope.Payload payload = envelope.payload();
    return new LendingEvent(
        typeOf(envelope.type()),
        payload.readerNumber(),
        payload.email(),
        payload.phone(),
        payload.lendingNumber(),
        payload.startDate(),
        payload.limitDate(),
        payload.returnedDate());
  }

  private static LendingEventType typeOf(String type) {
    return switch (type) {
      case "LendingCreated" -> LendingEventType.CREATED;
      case "LendingRenewed" -> LendingEventType.RENEWED;
      case "LendingReturned" -> LendingEventType.RETURNED;
      case "LendingOverdue" -> LendingEventType.OVERDUE;
      default -> throw new AmqpRejectAndDontRequeueException("Unknown lending event " + type);
    };
  }
}
