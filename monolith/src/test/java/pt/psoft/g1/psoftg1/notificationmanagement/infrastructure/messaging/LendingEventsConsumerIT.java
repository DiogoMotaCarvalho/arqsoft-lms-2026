package pt.psoft.g1.psoftg1.notificationmanagement.infrastructure.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.annotation.DirtiesContext;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import pt.psoft.g1.psoftg1.notificationmanagement.infrastructure.NotificationRecordRepository;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(
    properties = {
      "lms.messaging.enabled=true",
      "spring.rabbitmq.listener.simple.auto-startup=true",
      "spring.rabbitmq.listener.simple.default-requeue-rejected=false",
      "spring.rabbitmq.listener.simple.retry.enabled=true",
      "spring.rabbitmq.listener.simple.retry.max-attempts=3",
      "spring.rabbitmq.listener.simple.retry.initial-interval=100ms"
    })
@DirtiesContext
class LendingEventsConsumerIT {

  private static final Duration TIMEOUT = Duration.ofSeconds(20);

  @Container @ServiceConnection
  static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:3-management-alpine");

  @Autowired private RabbitTemplate rabbitTemplate;

  @Autowired private NotificationRecordRepository notificationRecordRepository;

  @Autowired private ProcessedMessageRepository processedMessageRepository;

  @Test
  void ensureLendingCreatedInLmsLendingsIsNotifiedOnce() {
    send("it-created-1");
    send("it-created-1");

    await()
        .atMost(TIMEOUT)
        .until(() -> !notificationRecordRepository.findByLendingNumber("2026/9001").isEmpty());
    await().atMost(TIMEOUT).until(() -> processedMessageRepository.existsById("it-created-1"));
    int notified = notificationRecordRepository.findByLendingNumber("2026/9001").size();
    await()
        .pollDelay(Duration.ofSeconds(1))
        .atMost(TIMEOUT)
        .until(() -> rabbitTemplate.receive(LendingEventsConsumer.QUEUE) == null);
    assertThat(notificationRecordRepository.findByLendingNumber("2026/9001")).hasSize(notified);
  }

  @Test
  void ensureUnreadableEventGoesToTheDeadLetterQueue() {
    rabbitTemplate.send(
        "lms.events",
        "lendings.lending.created",
        MessageBuilder.withBody("not an envelope".getBytes(StandardCharsets.UTF_8)).build());

    assertThat(rabbitTemplate.receive(LendingEventsConsumer.QUEUE + ".dlq", TIMEOUT.toMillis()))
        .isNotNull();
  }

  private void send(String messageId) {
    String body =
        "{\"messageId\":\""
            + messageId
            + "\",\"correlationId\":\""
            + messageId
            + "\",\"type\":\"LendingCreated\",\"version\":1,"
            + "\"occurredAt\":\"2026-12-01T10:00:00Z\",\"payload\":{"
            + "\"lendingNumber\":\"2026/9001\",\"copyId\":\"9782826012092-1\","
            + "\"isbn\":\"9782826012092\",\"readerNumber\":\"2026/1\","
            + "\"email\":\"manuel@gmail.com\",\"phone\":\"919191919\","
            + "\"startDate\":\"2026-12-01\",\"limitDate\":\"2026-12-16\",\"returnedDate\":null}}";
    rabbitTemplate.send(
        "lms.events",
        "lendings.lending.created",
        MessageBuilder.withBody(body.getBytes(StandardCharsets.UTF_8))
            .setMessageId(messageId)
            .build());
  }
}
