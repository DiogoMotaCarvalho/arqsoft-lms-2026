package pt.psoft.g1.psoftg1.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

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
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.annotation.DirtiesContext;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import pt.psoft.g1.psoftg1.exceptions.LendingForbiddenException;
import pt.psoft.g1.psoftg1.lendingmanagement.model.Lending;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.CopyReplica;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.CopyStatus;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.MembershipStatus;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.ReaderReplica;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.CopyReplicaRepository;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.ReaderReplicaRepository;
import pt.psoft.g1.psoftg1.lendingmanagement.services.CreateLendingRequest;
import pt.psoft.g1.psoftg1.lendingmanagement.services.LendingService;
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
class LendingSuspensionIntegrationTest {

    private static final String REPLIES_PROBE = "test.lendings-replies-probe";

    private static final long TIMEOUT_MS = Duration.ofSeconds(20).toMillis();

    @Container @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @Container @ServiceConnection
    static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:3-management-alpine");

    @Autowired private CopyReplicaRepository copyReplicaRepository;

    @Autowired private ReaderReplicaRepository readerReplicaRepository;

    @Autowired private LendingService lendingService;

    @Autowired private MessageCodec codec;

    @Autowired private RabbitTemplate rabbitTemplate;

    @Autowired private AmqpAdmin amqpAdmin;

    @BeforeEach
    void bindProbeQueue() {
        Queue replies = new Queue(REPLIES_PROBE, false, false, false);
        DirectExchange commands = new DirectExchange(Exchanges.COMMANDS, true, false);
        amqpAdmin.declareQueue(replies);
        amqpAdmin.declareExchange(commands);
        amqpAdmin.declareBinding(BindingBuilder.bind(replies).to(commands).with("process.replies"));
        amqpAdmin.purgeQueue(REPLIES_PROBE, false);
    }

    @Test
    void ensureSuspendedReaderCannotBorrowUntilLendingIsResumed() {
        readerReplicaRepository.save(reader("2026/91"));
        copyReplicaRepository.save(copy("9789723716160-91"));

        send("SuspendLending", "lendings.reader.suspend", "saga-ok", "2026/91");

        MessageEnvelope suspended = receive();
        assertThat(suspended.type()).isEqualTo("LendingSuspended");
        assertThat(suspended.correlationId()).isEqualTo("saga-ok");
        assertThrows(LendingForbiddenException.class, () -> lend("2026/91"));

        send("ResumeLending", "lendings.reader.resume", "saga-ok", "2026/91");

        assertThat(receive().type()).isEqualTo("LendingResumed");
        assertThat(lend("2026/91").getReaderNumber()).isEqualTo("2026/91");
    }

    @Test
    void ensureReaderWithActiveLoansIsRejectedWithTheLoans() {
        readerReplicaRepository.save(reader("2026/92"));
        copyReplicaRepository.save(copy("9789723716160-92"));
        Lending lending = lend("2026/92");

        send("SuspendLending", "lendings.reader.suspend", "saga-rejected", "2026/92");

        MessageEnvelope reply = receive();
        assertThat(reply.type()).isEqualTo("LendingSuspensionRejected");
        assertThat(reply.correlationId()).isEqualTo("saga-rejected");
        assertThat(reply.payload().get("command").asString()).isEqualTo("SuspendLending");
        assertThat(reply.payload().get("activeLoans").get(0).asString())
                .isEqualTo(lending.getLendingNumber());
        assertThat(readerReplicaRepository.findByReaderNumber("2026/92").orElseThrow().canBorrow())
                .isTrue();
    }

    private Lending lend(String readerNumber) {
        return lendingService.create(new CreateLendingRequest("9789723716160", readerNumber));
    }

    private MessageEnvelope receive() {
        Message message = rabbitTemplate.receive(REPLIES_PROBE, TIMEOUT_MS);
        assertThat(message).isNotNull();
        return codec.read(message.getBody());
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

    private static ReaderReplica reader(String readerNumber) {
        return new ReaderReplica(
                readerNumber, readerNumber + "@example.org", "919191919", MembershipStatus.ACTIVE);
    }

    private static CopyReplica copy(String copyId) {
        return new CopyReplica(copyId, "9789723716160", "Title", CopyStatus.AVAILABLE);
    }
}
