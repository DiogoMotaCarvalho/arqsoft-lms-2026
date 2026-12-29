package pt.psoft.g1.psoftg1.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.annotation.DirtiesContext;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import pt.psoft.g1.psoftg1.bookmanagement.infrastructure.messaging.LendingEventsListener;
import pt.psoft.g1.psoftg1.bookmanagement.model.CopyStatus;
import pt.psoft.g1.psoftg1.bookmanagement.repositories.BookCopyRepository;
import pt.psoft.g1.psoftg1.shared.messaging.Exchanges;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.MessageEnvelope;
import pt.psoft.g1.psoftg1.shared.messaging.MessagingConfig;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(
        properties = {
            "spring.profiles.active=bootstrap",
            "lms.messaging.enabled=true",
            "lms.messaging.outbox.poll-delay-ms=100",
            "spring.jpa.hibernate.ddl-auto=create-drop",
            "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.PostgreSQLDialect",
            "spring.datasource.driver-class-name=org.postgresql.Driver",
            "spring.rabbitmq.publisher-confirm-type=simple",
            "spring.rabbitmq.listener.simple.auto-startup=true",
            "spring.rabbitmq.listener.simple.default-requeue-rejected=false",
            "spring.rabbitmq.listener.simple.retry.enabled=true",
            "spring.rabbitmq.listener.simple.retry.max-attempts=3",
            "spring.rabbitmq.listener.simple.retry.initial-interval=100ms",
            "spring.rabbitmq.listener.simple.retry.multiplier=2"
        })
@DirtiesContext
class MessagingIntegrationTest {

    private static final String PROBE_QUEUE = "test.books-probe";

    private static final String COPY_ID = "9789720706386-1";

    private static final Duration TIMEOUT = Duration.ofSeconds(20);

    @Container @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @Container @ServiceConnection
    static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:3-management-alpine");

    @Autowired private BookCopyRepository bookCopyRepository;

    @Autowired private MessageCodec codec;

    @Autowired private RabbitTemplate rabbitTemplate;

    @Autowired private AmqpAdmin amqpAdmin;

    @BeforeEach
    void bindProbeQueue() {
        Queue probe = new Queue(PROBE_QUEUE, false, false, false);
        TopicExchange events = new TopicExchange(Exchanges.EVENTS, true, false);
        amqpAdmin.declareQueue(probe);
        amqpAdmin.declareExchange(events);
        amqpAdmin.declareBinding(BindingBuilder.bind(probe).to(events).with("books.copy.*"));
        amqpAdmin.purgeQueue(PROBE_QUEUE, false);
    }

    @Test
    void ensureLendingEventsMoveTheCopyAndAnnounceEachStatus() {
        MessageEnvelope created = lendingEvent("LendingCreated");

        send("lendings.lending.created", created);
        send("lendings.lending.created", created);

        MessageEnvelope lent = codec.read(receive().getBody());
        assertThat(lent.type()).isEqualTo("CopyStatusChanged");
        assertThat(lent.payload().get("copyId").asString()).isEqualTo(COPY_ID);
        assertThat(lent.payload().get("status").asString()).isEqualTo("LENT");
        assertThat(bookCopyRepository.findByCopyId(COPY_ID).get().getStatus())
                .isEqualTo(CopyStatus.LENT);

        send("lendings.lending.returned", lendingEvent("LendingReturned"));

        MessageEnvelope available = codec.read(receive().getBody());
        assertThat(available.payload().get("status").asString()).isEqualTo("AVAILABLE");
        assertThat(available.payload().get("version").asLong())
                .isGreaterThan(lent.payload().get("version").asLong());
        assertThat(rabbitTemplate.receive(PROBE_QUEUE, 1000)).isNull();
    }

    @Test
    void ensureMessageThatFailsThreeTimesGoesToTheDeadLetterQueue() {
        send("lendings.lending.created", lendingEventFor("9789720706386-404"));

        Message deadLetter =
                rabbitTemplate.receive(
                        LendingEventsListener.QUEUE + MessagingConfig.DEAD_LETTER_SUFFIX,
                        TIMEOUT.toMillis());

        assertThat(deadLetter).isNotNull();
    }

    private Message receive() {
        Message message = rabbitTemplate.receive(PROBE_QUEUE, TIMEOUT.toMillis());
        assertThat(message).isNotNull();
        return message;
    }

    private MessageEnvelope lendingEvent(String type) {
        return codec.envelope(
                type, null, Map.of("lendingNumber", "2026/1", "copyId", COPY_ID), Instant.now());
    }

    private MessageEnvelope lendingEventFor(String copyId) {
        return codec.envelope(
                "LendingCreated",
                null,
                Map.of("lendingNumber", "2026/2", "copyId", copyId),
                Instant.now());
    }

    private void send(String routingKey, MessageEnvelope envelope) {
        rabbitTemplate.send(
                Exchanges.EVENTS,
                routingKey,
                MessageBuilder.withBody(codec.write(envelope).getBytes(StandardCharsets.UTF_8))
                        .setMessageId(envelope.messageId())
                        .build());
    }
}
