package pt.psoft.g1.psoftg1.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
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
import pt.psoft.g1.psoftg1.bookmanagement.model.BookCopy;
import pt.psoft.g1.psoftg1.bookmanagement.model.CopyStatus;
import pt.psoft.g1.psoftg1.bookmanagement.repositories.BookCopyRepository;
import pt.psoft.g1.psoftg1.bookmanagement.services.BookCopyService;
import pt.psoft.g1.psoftg1.bookmanagement.services.CopyLossCommand;
import pt.psoft.g1.psoftg1.shared.messaging.Exchanges;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.MessageEnvelope;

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
class CopyLossIntegrationTest {

    private static final String REPLIES_PROBE = "test.books-loss-replies-probe";

    private static final String EVENTS_PROBE = "test.books-copy-events-probe";

    private static final Duration TIMEOUT = Duration.ofSeconds(20);

    @Container @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @Container @ServiceConnection
    static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:3-management-alpine");

    @Autowired private BookCopyRepository bookCopyRepository;

    @Autowired private BookCopyService bookCopyService;

    @Autowired private MessageCodec codec;

    @Autowired private RabbitTemplate rabbitTemplate;

    @Autowired private AmqpAdmin amqpAdmin;

    @BeforeEach
    void bindProbeQueues() {
        Queue replies = new Queue(REPLIES_PROBE, false, false, false);
        Queue events = new Queue(EVENTS_PROBE, false, false, false);
        DirectExchange commands = new DirectExchange(Exchanges.COMMANDS, true, false);
        TopicExchange eventsExchange = new TopicExchange(Exchanges.EVENTS, true, false);
        amqpAdmin.declareQueue(replies);
        amqpAdmin.declareQueue(events);
        amqpAdmin.declareExchange(commands);
        amqpAdmin.declareExchange(eventsExchange);
        amqpAdmin.declareBinding(BindingBuilder.bind(replies).to(commands).with("process.replies"));
        amqpAdmin.declareBinding(
                BindingBuilder.bind(events).to(eventsExchange).with("books.copy.status-changed"));
        amqpAdmin.purgeQueue(REPLIES_PROBE, false);
        amqpAdmin.purgeQueue(EVENTS_PROBE, false);
    }

    @Test
    void ensureLentCopyIsMarkedLostAnnouncedAndRestored() {
        String copyId = lentCopy();

        send("books.copy.mark-lost", "MarkCopyLost", "saga-loss", copyId);

        MessageEnvelope marked = receive(REPLIES_PROBE);
        assertThat(marked.type()).isEqualTo("CopyMarkedLost");
        assertThat(marked.correlationId()).isEqualTo("saga-loss");
        assertThat(statusOf(copyId)).isEqualTo(CopyStatus.LOST);
        MessageEnvelope lost = receive(EVENTS_PROBE);
        assertThat(lost.payload().get("status").asString()).isEqualTo("LOST");

        send("books.copy.restore-lost", "RestoreLostCopy", "saga-loss", copyId);

        assertThat(receive(REPLIES_PROBE).type()).isEqualTo("LostCopyRestored");
        assertThat(statusOf(copyId)).isEqualTo(CopyStatus.LENT);
    }

    @Test
    void ensureUnknownCopyIsRejected() {
        send("books.copy.mark-lost", "MarkCopyLost", "saga-unknown", "9782826012092-999");

        MessageEnvelope reply = receive(REPLIES_PROBE);
        assertThat(reply.type()).isEqualTo("CommandRejected");
        assertThat(reply.payload().get("command").asString()).isEqualTo("MarkCopyLost");
    }

    private String lentCopy() {
        BookCopy copy = bookCopyService.create("9789723716160");
        bookCopyService.lend(copy.getCopyId(), "2026/1");
        receive(EVENTS_PROBE);
        return copy.getCopyId();
    }

    private CopyStatus statusOf(String copyId) {
        return bookCopyRepository.findByCopyId(copyId).orElseThrow().getStatus();
    }

    private MessageEnvelope receive(String queue) {
        Message message = rabbitTemplate.receive(queue, TIMEOUT.toMillis());
        assertThat(message).isNotNull();
        return codec.read(message.getBody());
    }

    private void send(String key, String type, String sagaId, String copyId) {
        MessageEnvelope envelope =
                codec.envelope(type, sagaId, new CopyLossCommand(copyId), Instant.now());
        rabbitTemplate.send(
                Exchanges.COMMANDS,
                key,
                MessageBuilder.withBody(codec.write(envelope).getBytes(StandardCharsets.UTF_8))
                        .setMessageId(envelope.messageId())
                        .build());
    }
}
