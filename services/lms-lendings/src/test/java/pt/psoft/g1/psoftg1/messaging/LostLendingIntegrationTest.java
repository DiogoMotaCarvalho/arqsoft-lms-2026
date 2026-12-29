package pt.psoft.g1.psoftg1.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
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
import pt.psoft.g1.psoftg1.lendingmanagement.infrastructure.messaging.ReaderPayload;
import pt.psoft.g1.psoftg1.lendingmanagement.model.Lending;
import pt.psoft.g1.psoftg1.lendingmanagement.model.LendingOutcome;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.CopyReplica;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.CopyStatus;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.MembershipStatus;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.ReaderReplica;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.CopyReplicaRepository;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.LendingRepository;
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
            "spring.rabbitmq.listener.simple.retry.initial-interval=100ms"
        })
@DirtiesContext
class LostLendingIntegrationTest {

    private static final String REPLIES_PROBE = "test.lendings-replies-probe";

    private static final Duration TIMEOUT = Duration.ofSeconds(20);

    @Container @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @Container @ServiceConnection
    static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:3-management-alpine");

    @Autowired private CopyReplicaRepository copyReplicaRepository;

    @Autowired private ReaderReplicaRepository readerReplicaRepository;

    @Autowired private LendingRepository lendingRepository;

    @Autowired private LendingService lendingService;

    @Autowired private MessageCodec codec;

    @Autowired private RabbitTemplate rabbitTemplate;

    @Autowired private AmqpAdmin amqpAdmin;

    @BeforeEach
    void bindRepliesProbe() {
        DirectExchange commands = new DirectExchange(Exchanges.COMMANDS, true, false);
        Queue probe = new Queue(REPLIES_PROBE, false, false, false);
        amqpAdmin.declareExchange(commands);
        amqpAdmin.declareQueue(probe);
        amqpAdmin.declareBinding(BindingBuilder.bind(probe).to(commands).with("process.replies"));
        amqpAdmin.purgeQueue(REPLIES_PROBE, false);
    }

    @Test
    void ensureLossClosesTheLendingKeepsItsHistoryAndABlockedReaderCannotBorrow() {
        Lending lending = activeLending("9789723716160", "2026/91");

        sendCommand("CloseLendingAsLost", "saga-loss", lending.getLendingNumber());

        MessageEnvelope reply = awaitReply();
        assertThat(reply.type()).isEqualTo("LendingClosedAsLost");
        assertThat(reply.correlationId()).isEqualTo("saga-loss");
        assertThat(reply.payload().get("copyId").asString()).isEqualTo("9789723716160-1");
        assertThat(reply.payload().get("readerNumber").asString()).isEqualTo("2026/91");
        Lending lost =
                lendingRepository.findByLendingNumber(lending.getLendingNumber()).orElseThrow();
        assertThat(lost.getOutcome()).isEqualTo(LendingOutcome.LOST);
        assertThat(lost.getReaderNumber()).isEqualTo("2026/91");
        assertThat(lost.getCopyId()).isEqualTo("9789723716160-1");

        sendEvent(
                "readers.reader.status-changed",
                codec.envelope(
                        "ReaderStatusChanged",
                        null,
                        new ReaderPayload("2026/91", "ana@gmail.com", "939393939", "BLOCKED", 5L),
                        Instant.now()));
        await().atMost(TIMEOUT)
                .until(
                        () ->
                                readerReplicaRepository
                                        .findByReaderNumber("2026/91")
                                        .map(
                                                reader ->
                                                        reader.getStatus()
                                                                == MembershipStatus.BLOCKED)
                                        .orElse(false));
        copyReplicaRepository.save(
                new CopyReplica("9789720706386-1", "9789720706386", "Other", CopyStatus.AVAILABLE));
        assertThrows(
                LendingForbiddenException.class,
                () -> lendingService.create(new CreateLendingRequest("9789720706386", "2026/91")));
    }

    @Test
    void ensureClosingAnInactiveLendingIsRejectedAndReopenRestoresAnActiveLending() {
        Lending lending = activeLending("9789722328296", "2026/92");
        sendCommand("CloseLendingAsLost", "saga-a", lending.getLendingNumber());
        assertThat(awaitReply().type()).isEqualTo("LendingClosedAsLost");

        sendCommand("CloseLendingAsLost", "saga-b", lending.getLendingNumber());
        MessageEnvelope rejected = awaitReply();
        assertThat(rejected.type()).isEqualTo("CommandRejected");
        assertThat(rejected.payload().get("command").asString()).isEqualTo("CloseLendingAsLost");

        sendCommand("ReopenLending", "saga-a", lending.getLendingNumber());
        assertThat(awaitReply().type()).isEqualTo("LendingReopened");
        assertThat(
                        lendingRepository
                                .findByLendingNumber(lending.getLendingNumber())
                                .orElseThrow()
                                .isActive())
                .isTrue();
    }

    private Lending activeLending(String isbn, String readerNumber) {
        copyReplicaRepository.save(
                new CopyReplica(isbn + "-1", isbn, "Title", CopyStatus.AVAILABLE));
        readerReplicaRepository.save(
                new ReaderReplica(
                        readerNumber, "ana@gmail.com", "939393939", MembershipStatus.ACTIVE));
        return lendingService.create(new CreateLendingRequest(isbn, readerNumber));
    }

    private MessageEnvelope awaitReply() {
        Message received = rabbitTemplate.receive(REPLIES_PROBE, TIMEOUT.toMillis());
        assertThat(received).isNotNull();
        return codec.read(received.getBody());
    }

    private void sendCommand(String type, String sagaId, String lendingNumber) {
        String key =
                "ReopenLending".equals(type)
                        ? "lendings.lending.reopen"
                        : "lendings.lending.close-as-lost";
        MessageEnvelope envelope =
                codec.envelope(type, sagaId, Map.of("lendingNumber", lendingNumber), Instant.now());
        rabbitTemplate.send(Exchanges.COMMANDS, key, amqp(envelope));
    }

    private void sendEvent(String routingKey, MessageEnvelope envelope) {
        rabbitTemplate.send(Exchanges.EVENTS, routingKey, amqp(envelope));
    }

    private Message amqp(MessageEnvelope envelope) {
        return MessageBuilder.withBody(codec.write(envelope).getBytes(StandardCharsets.UTF_8))
                .setMessageId(envelope.messageId())
                .build();
    }
}
