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
class MembershipIntegrationTest {

    private static final String REPLIES_PROBE = "test.readers-membership-replies-probe";

    private static final String EVENTS_PROBE = "test.readers-membership-events-probe";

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
        TopicExchange domainEvents = new TopicExchange(Exchanges.EVENTS, true, false);
        amqpAdmin.declareQueue(replies);
        amqpAdmin.declareQueue(events);
        amqpAdmin.declareExchange(commands);
        amqpAdmin.declareExchange(domainEvents);
        amqpAdmin.declareBinding(BindingBuilder.bind(replies).to(commands).with("process.replies"));
        amqpAdmin.declareBinding(
                BindingBuilder.bind(events).to(domainEvents).with("readers.reader.status-changed"));
        amqpAdmin.purgeQueue(REPLIES_PROBE, false);
        amqpAdmin.purgeQueue(EVENTS_PROBE, false);
    }

    @Test
    void ensureMembershipIsClosedThenReopenedAndEachChangeIsAnnounced() {
        readerRepository.save(reader(41));

        send("CloseMembership", "readers.membership.close", "saga-ok");

        MessageEnvelope closed = receive(REPLIES_PROBE);
        assertThat(closed.type()).isEqualTo("MembershipClosed");
        assertThat(closed.correlationId()).isEqualTo("saga-ok");
        assertThat(closed.payload().get("userId").asString()).isEqualTo("reader41@example.org");
        assertThat(receive(EVENTS_PROBE).payload().get("status").asString()).isEqualTo("CLOSED");
        assertThat(statusOf(41)).isEqualTo(MembershipStatus.CLOSED);

        send("ReopenMembership", "readers.membership.reopen", "saga-ok");

        assertThat(receive(REPLIES_PROBE).type()).isEqualTo("MembershipReopened");
        assertThat(receive(EVENTS_PROBE).payload().get("status").asString()).isEqualTo("ACTIVE");
        assertThat(statusOf(41)).isEqualTo(MembershipStatus.ACTIVE);
    }

    @Test
    void ensureClosureOfAnUnknownReaderIsRejected() {
        send("CloseMembership", "readers.membership.close", "saga-unknown", "2025/99");

        MessageEnvelope reply = receive(REPLIES_PROBE);
        assertThat(reply.type()).isEqualTo("CommandRejected");
        assertThat(reply.payload().get("command").asString()).isEqualTo("CloseMembership");
    }

    private MembershipStatus statusOf(int sequence) {
        return readerRepository
                .findByReaderNumber("2025/" + sequence)
                .orElseThrow()
                .getMembershipStatus();
    }

    private MessageEnvelope receive(String queue) {
        Message message = rabbitTemplate.receive(queue, TIMEOUT_MS);
        assertThat(message).isNotNull();
        return codec.read(message.getBody());
    }

    private void send(String type, String routingKey, String sagaId) {
        send(type, routingKey, sagaId, "2025/41");
    }

    private void send(String type, String routingKey, String sagaId, String readerNumber) {
        MessageEnvelope envelope =
                codec.envelope(type, sagaId, Map.of("readerNumber", readerNumber), Instant.now());
        rabbitTemplate.send(
                Exchanges.COMMANDS,
                routingKey,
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
                null);
    }
}
