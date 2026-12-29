package pt.psoft.g1.psoftg1.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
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
import pt.psoft.g1.psoftg1.readermanagement.model.MembershipStatus;
import pt.psoft.g1.psoftg1.readermanagement.model.ReaderDetails;
import pt.psoft.g1.psoftg1.readermanagement.model.ReaderNumber;
import pt.psoft.g1.psoftg1.readermanagement.repositories.ReaderRepository;
import pt.psoft.g1.psoftg1.shared.messaging.Exchanges;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.MessageEnvelope;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(
        properties = {
            "lms.messaging.enabled=true",
            "lms.messaging.outbox.poll-delay-ms=100",
            "spring.jpa.hibernate.ddl-auto=create-drop",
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
class ReaderBlockIntegrationTest {

    private static final String REPLIES_PROBE = "test.readers-block-replies-probe";

    private static final String EVENTS_PROBE = "test.readers-status-events-probe";

    private static final long TIMEOUT_MS = Duration.ofSeconds(20).toMillis();

    @Container @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @Container @ServiceConnection
    static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:3-management-alpine");

    @Autowired private ReaderRepository readerRepository;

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
                BindingBuilder.bind(events)
                        .to(eventsExchange)
                        .with("readers.reader.status-changed"));
        amqpAdmin.purgeQueue(REPLIES_PROBE, false);
        amqpAdmin.purgeQueue(EVENTS_PROBE, false);
    }

    @Test
    void ensureActiveReaderIsBlockedAndTheChangeIsAnnounced() {
        readerRepository.save(reader(11));

        send("saga-block", "2025/11");

        MessageEnvelope reply = receive(REPLIES_PROBE);
        assertThat(reply.type()).isEqualTo("ReaderBlocked");
        assertThat(reply.correlationId()).isEqualTo("saga-block");
        MessageEnvelope event = receive(EVENTS_PROBE);
        assertThat(event.type()).isEqualTo("ReaderStatusChanged");
        assertThat(event.payload().get("status").asString()).isEqualTo("BLOCKED");
        assertThat(
                        readerRepository
                                .findByReaderNumber("2025/11")
                                .orElseThrow()
                                .getMembershipStatus())
                .isEqualTo(MembershipStatus.BLOCKED);
    }

    @Test
    void ensureClosedReaderIsRejected() {
        ReaderDetails closed = reader(12);
        closed.closeMembership();
        readerRepository.save(closed);

        send("saga-closed", "2025/12");

        MessageEnvelope reply = receive(REPLIES_PROBE);
        assertThat(reply.type()).isEqualTo("CommandRejected");
        assertThat(reply.payload().get("command").asString()).isEqualTo("BlockReader");
    }

    private MessageEnvelope receive(String queue) {
        Message message = rabbitTemplate.receive(queue, TIMEOUT_MS);
        assertThat(message).isNotNull();
        return codec.read(message.getBody());
    }

    private void send(String sagaId, String readerNumber) {
        MessageEnvelope envelope =
                codec.envelope(
                        "BlockReader", sagaId, Map.of("readerNumber", readerNumber), Instant.now());
        rabbitTemplate.send(
                Exchanges.COMMANDS,
                "readers.reader.block",
                MessageBuilder.withBody(codec.write(envelope).getBytes(StandardCharsets.UTF_8))
                        .setMessageId(envelope.messageId())
                        .build());
    }

    private static ReaderDetails reader(int sequence) {
        return new ReaderDetails(
                new ReaderNumber(2025, sequence),
                "reader" + sequence + "@example.org",
                "Reader Name",
                "2000-01-01",
                "919191919",
                true,
                false,
                false,
                null,
                List.of());
    }
}
