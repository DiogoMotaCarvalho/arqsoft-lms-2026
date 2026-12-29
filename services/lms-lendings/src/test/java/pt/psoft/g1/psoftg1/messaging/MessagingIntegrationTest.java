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
import org.springframework.amqp.core.Binding;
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
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import pt.psoft.g1.psoftg1.lendingmanagement.infrastructure.messaging.CopyPayload;
import pt.psoft.g1.psoftg1.lendingmanagement.infrastructure.messaging.ReaderPayload;
import pt.psoft.g1.psoftg1.lendingmanagement.infrastructure.messaging.ReplicaEventsListener;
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
import pt.psoft.g1.psoftg1.shared.messaging.MessagingConfig;
import pt.psoft.g1.psoftg1.shared.messaging.Outbox;
import pt.psoft.g1.psoftg1.shared.messaging.OutboxRepository;
import pt.psoft.g1.psoftg1.shared.messaging.ProcessedMessageRepository;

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
class MessagingIntegrationTest {

    private static final String PROBE_QUEUE = "test.lendings-probe";

    private static final Duration TIMEOUT = Duration.ofSeconds(20);

    @Container @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @Container @ServiceConnection
    static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:3-management-alpine");

    @Autowired private Outbox outbox;

    @Autowired private OutboxRepository outboxRepository;

    @Autowired private ProcessedMessageRepository processedMessageRepository;

    @Autowired private CopyReplicaRepository copyReplicaRepository;

    @Autowired private ReaderReplicaRepository readerReplicaRepository;

    @Autowired private MessageCodec codec;

    @Autowired private LendingService lendingService;

    @Autowired private RabbitTemplate rabbitTemplate;

    @Autowired private AmqpAdmin amqpAdmin;

    @Autowired private TransactionTemplate transactionTemplate;

    @BeforeEach
    void bindProbeQueue() {
        Queue probe = new Queue(PROBE_QUEUE, false, false, false);
        amqpAdmin.declareQueue(probe);
        amqpAdmin.declareExchange(new TopicExchange(Exchanges.EVENTS, true, false));
        Binding binding =
                BindingBuilder.bind(probe)
                        .to(new TopicExchange(Exchanges.EVENTS))
                        .with("lendings.lending.*");
        amqpAdmin.declareBinding(binding);
        amqpAdmin.purgeQueue(PROBE_QUEUE, false);
    }

    @Test
    void ensureCommittedOutboxRowIsPublishedWithItsEnvelopeAndMarked() {
        MessageEnvelope envelope =
                transactionTemplate.execute(
                        status ->
                                outbox.publishEvent(
                                        "lendings.lending.created",
                                        "LendingCreated",
                                        Map.of("lendingNumber", "2026/1")));

        Message received = rabbitTemplate.receive(PROBE_QUEUE, TIMEOUT.toMillis());

        assertThat(received).isNotNull();
        assertThat(received.getMessageProperties().getMessageId()).isEqualTo(envelope.messageId());
        assertThat(codec.read(received.getBody())).isEqualTo(envelope);
        await().atMost(TIMEOUT)
                .until(
                        () ->
                                outboxRepository
                                        .findById(envelope.messageId())
                                        .map(row -> row.getPublishedAt() != null)
                                        .orElse(false));
    }

    @Test
    void ensureCreatedLendingIsPublishedAsLendingCreated() {
        copyReplicaRepository.save(
                new CopyReplica("9789723716160-1", "9789723716160", "Title", CopyStatus.AVAILABLE));
        readerReplicaRepository.save(
                new ReaderReplica(
                        "2026/88", "rui@gmail.com", "939393939", MembershipStatus.ACTIVE));

        Lending lending =
                lendingService.create(new CreateLendingRequest("9789723716160", "2026/88"));

        Message received = rabbitTemplate.receive(PROBE_QUEUE, TIMEOUT.toMillis());
        assertThat(received).isNotNull();
        MessageEnvelope envelope = codec.read(received.getBody());
        assertThat(envelope.type()).isEqualTo("LendingCreated");
        assertThat(envelope.payload().get("lendingNumber").asString())
                .isEqualTo(lending.getLendingNumber());
        assertThat(envelope.payload().get("copyId").asString()).isEqualTo("9789723716160-1");
    }

    @Test
    void ensureRolledBackChangeLeavesNoOutboxRow() {
        MessageEnvelope envelope =
                transactionTemplate.execute(
                        status -> {
                            status.setRollbackOnly();
                            return outbox.publishEvent(
                                    "lendings.lending.created", "LendingCreated", Map.of());
                        });

        assertThat(outboxRepository.findById(envelope.messageId())).isEmpty();
    }

    @Test
    void ensureOutboxRefusesAWriteOutsideATransaction() {
        assertThrows(
                IllegalTransactionStateException.class,
                () -> outbox.publishEvent("lendings.lending.created", "LendingCreated", Map.of()));
    }

    @Test
    void ensureCopyEventsFeedTheCopyReplicaOnceEach() {
        MessageEnvelope created =
                codec.envelope(
                        "CopyCreated",
                        null,
                        new CopyPayload(
                                "9789720706386-7", "9789720706386", "Title", "AVAILABLE", 0L),
                        Instant.now());
        MessageEnvelope lent =
                codec.envelope(
                        "CopyStatusChanged",
                        null,
                        new CopyPayload("9789720706386-7", "9789720706386", "Title", "LENT", 1L),
                        Instant.now());

        send("books.copy.created", created);
        send("books.copy.status-changed", lent);
        send("books.copy.status-changed", lent);

        await().atMost(TIMEOUT)
                .until(
                        () ->
                                copyReplicaRepository
                                        .findByCopyId("9789720706386-7")
                                        .map(copy -> copy.getStatus() == CopyStatus.LENT)
                                        .orElse(false));
        await().atMost(TIMEOUT)
                .until(() -> processedMessageRepository.existsById(lent.messageId()));
        assertThat(rabbitTemplate.receive(deadLetterQueue(), 1000)).isNull();
    }

    @Test
    void ensureReaderEventsFeedTheReaderReplica() {
        send(
                "readers.reader.registered",
                codec.envelope(
                        "ReaderRegistered",
                        null,
                        new ReaderPayload("2026/77", "joana@gmail.com", "929292929", "ACTIVE", 0L),
                        Instant.now()));
        send(
                "readers.reader.status-changed",
                codec.envelope(
                        "ReaderStatusChanged",
                        null,
                        new ReaderPayload("2026/77", "joana@gmail.com", "929292929", "BLOCKED", 1L),
                        Instant.now()));

        await().atMost(TIMEOUT)
                .until(
                        () ->
                                readerReplicaRepository
                                        .findByReaderNumber("2026/77")
                                        .map(r -> r.getStatus() == MembershipStatus.BLOCKED)
                                        .orElse(false));
    }

    @Test
    void ensureMessageThatFailsThreeTimesGoesToTheDeadLetterQueue() {
        rabbitTemplate.send(
                Exchanges.EVENTS,
                "books.copy.created",
                MessageBuilder.withBody("not an envelope".getBytes(StandardCharsets.UTF_8))
                        .setMessageId("poison-1")
                        .build());

        Message deadLetter = rabbitTemplate.receive(deadLetterQueue(), TIMEOUT.toMillis());

        assertThat(deadLetter).isNotNull();
        assertThat(deadLetter.getMessageProperties().getMessageId()).isEqualTo("poison-1");
    }

    private void send(String routingKey, MessageEnvelope envelope) {
        rabbitTemplate.send(
                Exchanges.EVENTS,
                routingKey,
                MessageBuilder.withBody(codec.write(envelope).getBytes(StandardCharsets.UTF_8))
                        .setMessageId(envelope.messageId())
                        .build());
    }

    private static String deadLetterQueue() {
        return ReplicaEventsListener.QUEUE + MessagingConfig.DEAD_LETTER_SUFFIX;
    }
}
