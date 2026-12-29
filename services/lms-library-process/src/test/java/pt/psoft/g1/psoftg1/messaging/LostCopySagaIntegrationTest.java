package pt.psoft.g1.psoftg1.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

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
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.annotation.DirtiesContext;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import pt.psoft.g1.psoftg1.lostcopy.services.LostCopySaga;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaInstance;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaStatus;
import pt.psoft.g1.psoftg1.sagamanagement.repositories.SagaInstanceRepository;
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
class LostCopySagaIntegrationTest {

    private static final String LENDINGS_PROBE = "test.loss-lendings-probe";

    private static final String BOOKS_PROBE = "test.loss-books-probe";

    private static final String READERS_PROBE = "test.loss-readers-probe";

    private static final long TIMEOUT_MS = Duration.ofSeconds(20).toMillis();

    private static final Map<String, Object> CLOSED =
            Map.of(
                    "lendingNumber", "2025/7",
                    "copyId", "9782826012092-1",
                    "isbn", "9782826012092",
                    "readerNumber", "2025/3");

    @Container @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @Container @ServiceConnection
    static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:3-management-alpine");

    @Autowired private LostCopySaga lostCopy;

    @Autowired private SagaInstanceRepository sagaRepository;

    @Autowired private MessageCodec codec;

    @Autowired private RabbitTemplate rabbitTemplate;

    @Autowired private AmqpAdmin amqpAdmin;

    @BeforeEach
    void bindParticipantProbes() {
        DirectExchange commands = new DirectExchange(Exchanges.COMMANDS, true, false);
        amqpAdmin.declareExchange(commands);
        probe(
                commands,
                LENDINGS_PROBE,
                List.of("lendings.lending.close-as-lost", "lendings.lending.reopen"));
        probe(commands, BOOKS_PROBE, List.of("books.copy.mark-lost", "books.copy.restore-lost"));
        probe(commands, READERS_PROBE, List.of("readers.reader.block"));
    }

    @Test
    void ensureRepliesDriveTheSagaToCompletion() {
        SagaInstance saga = lostCopy.start("2025/7");

        MessageEnvelope close = assertCommand(LENDINGS_PROBE, "CloseLendingAsLost", saga);
        assertThat(close.payload().get("lendingNumber").asString()).isEqualTo("2025/7");
        reply(saga, "LendingClosedAsLost", CLOSED);
        MessageEnvelope mark = assertCommand(BOOKS_PROBE, "MarkCopyLost", saga);
        assertThat(mark.payload().get("copyId").asString()).isEqualTo("9782826012092-1");
        reply(saga, "CopyMarkedLost", Map.of("copyId", "9782826012092-1"));
        MessageEnvelope block = assertCommand(READERS_PROBE, "BlockReader", saga);
        assertThat(block.payload().get("readerNumber").asString()).isEqualTo("2025/3");
        reply(saga, "ReaderBlocked", Map.of("readerNumber", "2025/3"));

        SagaInstance done = awaitStatus(saga, SagaStatus.COMPLETED);
        assertThat(done.getPayload()).contains("\"readerNumber\":\"2025/3\"");
    }

    @Test
    void ensureFailedReaderBlockRestoresTheCopyAndReopensTheLending() {
        SagaInstance saga = lostCopy.start("2025/8");

        assertCommand(LENDINGS_PROBE, "CloseLendingAsLost", saga);
        reply(saga, "LendingClosedAsLost", CLOSED);
        assertCommand(BOOKS_PROBE, "MarkCopyLost", saga);
        reply(saga, "CopyMarkedLost", Map.of("copyId", "9782826012092-1"));
        assertCommand(READERS_PROBE, "BlockReader", saga);
        reply(saga, "CommandFailed", Map.of("command", "BlockReader", "reason", "database down"));
        assertCommand(BOOKS_PROBE, "RestoreLostCopy", saga);
        reply(saga, "LostCopyRestored", Map.of("copyId", "9782826012092-1"));
        assertCommand(LENDINGS_PROBE, "ReopenLending", saga);
        reply(saga, "LendingReopened", Map.of("lendingNumber", "2025/8"));

        assertThat(awaitStatus(saga, SagaStatus.COMPENSATED).getFailureReason())
                .isEqualTo("database down");
    }

    @Test
    void ensureRejectedClosureEndsCompensated() {
        SagaInstance saga = lostCopy.start("2025/9");

        assertCommand(LENDINGS_PROBE, "CloseLendingAsLost", saga);
        reply(
                saga,
                "CommandRejected",
                Map.of("command", "CloseLendingAsLost", "reason", "not active"));

        awaitStatus(saga, SagaStatus.COMPENSATED);
    }

    private void probe(DirectExchange commands, String name, List<String> keys) {
        Queue queue = new Queue(name, false, false, false);
        amqpAdmin.declareQueue(queue);
        keys.forEach(
                key -> amqpAdmin.declareBinding(BindingBuilder.bind(queue).to(commands).with(key)));
        amqpAdmin.purgeQueue(name, false);
    }

    private SagaInstance awaitStatus(SagaInstance saga, SagaStatus status) {
        await().atMost(Duration.ofMillis(TIMEOUT_MS))
                .until(
                        () ->
                                sagaRepository
                                                .findBySagaId(saga.getSagaId())
                                                .orElseThrow()
                                                .getStatus()
                                        == status);
        return sagaRepository.findBySagaId(saga.getSagaId()).orElseThrow();
    }

    private MessageEnvelope assertCommand(String queue, String type, SagaInstance saga) {
        Message message = rabbitTemplate.receive(queue, TIMEOUT_MS);
        assertThat(message).isNotNull();
        MessageEnvelope command = codec.read(message.getBody());
        assertThat(command.type()).isEqualTo(type);
        assertThat(command.correlationId()).isEqualTo(saga.getSagaId());
        return command;
    }

    private void reply(SagaInstance saga, String type, Object payload) {
        MessageEnvelope envelope = codec.envelope(type, saga.getSagaId(), payload, Instant.now());
        rabbitTemplate.send(
                Exchanges.COMMANDS,
                "process.replies",
                MessageBuilder.withBody(codec.write(envelope).getBytes(StandardCharsets.UTF_8))
                        .setMessageId(envelope.messageId())
                        .build());
    }
}
