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
import pt.psoft.g1.psoftg1.membershipclosure.services.MembershipClosureSaga;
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
class MembershipClosureSagaIntegrationTest {

    private static final String LENDINGS_PROBE = "test.process-lendings-probe";

    private static final String READERS_PROBE = "test.process-memberships-probe";

    private static final String USERS_PROBE = "test.process-users-probe";

    private static final long TIMEOUT_MS = Duration.ofSeconds(20).toMillis();

    @Container @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @Container @ServiceConnection
    static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:3-management-alpine");

    @Autowired private MembershipClosureSaga closure;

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
                List.of("lendings.reader.suspend", "lendings.reader.resume"));
        probe(
                commands,
                READERS_PROBE,
                List.of("readers.membership.close", "readers.membership.reopen"));
        probe(commands, USERS_PROBE, List.of("users.account.disable"));
    }

    @Test
    void ensureRepliesDriveTheSagaToCompletion() {
        SagaInstance saga = closure.start("2026/7");

        assertCommand(LENDINGS_PROBE, "SuspendLending", saga);
        reply(saga, "LendingSuspended", Map.of("readerNumber", "2026/7"));
        assertCommand(READERS_PROBE, "CloseMembership", saga);
        reply(saga, "MembershipClosed", membership("CLOSED"));
        MessageEnvelope disable = assertCommand(USERS_PROBE, "DisableUser", saga);
        assertThat(disable.payload().get("username").asString()).isEqualTo("manuel@gmail.com");
        reply(saga, "UserDisabled", Map.of("username", "manuel@gmail.com"));

        awaitStatus(saga, SagaStatus.COMPLETED);
    }

    @Test
    void ensureReaderWithActiveLoansEndsCompensatedWithTheLoans() {
        SagaInstance saga = closure.start("2026/8");

        assertCommand(LENDINGS_PROBE, "SuspendLending", saga);
        reply(
                saga,
                "LendingSuspensionRejected",
                Map.of(
                        "command", "SuspendLending",
                        "reason", "Reader 2026/8 has active loans",
                        "readerNumber", "2026/8",
                        "activeLoans", List.of("2026/10")));

        SagaInstance done = awaitStatus(saga, SagaStatus.COMPENSATED);
        assertThat(done.getPayload()).contains("\"activeLoans\":[\"2026/10\"]");
        assertThat(done.getFailureReason()).isEqualTo("Reader 2026/8 has active loans");
    }

    @Test
    void ensureFailedDisableIsCompensatedInReverseOrder() {
        SagaInstance saga = closure.start("2026/7");

        assertCommand(LENDINGS_PROBE, "SuspendLending", saga);
        reply(saga, "LendingSuspended", Map.of("readerNumber", "2026/7"));
        assertCommand(READERS_PROBE, "CloseMembership", saga);
        reply(saga, "MembershipClosed", membership("CLOSED"));
        assertCommand(USERS_PROBE, "DisableUser", saga);
        reply(saga, "CommandFailed", Map.of("command", "DisableUser", "reason", "database down"));
        assertCommand(READERS_PROBE, "ReopenMembership", saga);
        reply(saga, "MembershipReopened", membership("ACTIVE"));
        assertCommand(LENDINGS_PROBE, "ResumeLending", saga);
        reply(saga, "LendingResumed", Map.of("readerNumber", "2026/7"));

        assertThat(awaitStatus(saga, SagaStatus.COMPENSATED).getFailureReason())
                .isEqualTo("database down");
    }

    private void probe(DirectExchange commands, String name, List<String> routingKeys) {
        Queue queue = new Queue(name, false, false, false);
        amqpAdmin.declareQueue(queue);
        routingKeys.forEach(
                key -> amqpAdmin.declareBinding(BindingBuilder.bind(queue).to(commands).with(key)));
        amqpAdmin.purgeQueue(name, false);
    }

    private static Map<String, String> membership(String status) {
        return Map.of("readerNumber", "2026/7", "userId", "manuel@gmail.com", "status", status);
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
