package pt.psoft.g1.psoftg1.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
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
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import pt.psoft.g1.psoftg1.genreconsolidation.services.GenreConsolidationSaga;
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
@AutoConfigureMockMvc
@DirtiesContext
class GenreConsolidationSagaIntegrationTest {

    private static final String BOOKS_PROBE = "test.process-books-probe";

    private static final String READERS_PROBE = "test.process-readers-probe";

    private static final long TIMEOUT_MS = Duration.ofSeconds(20).toMillis();

    private static final List<String> ISBNS = List.of("9782826012092");

    @Container @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @Container @ServiceConnection
    static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:3-management-alpine");

    @Autowired private GenreConsolidationSaga consolidation;

    @Autowired private SagaInstanceRepository sagaRepository;

    @Autowired private MessageCodec codec;

    @Autowired private RabbitTemplate rabbitTemplate;

    @Autowired private AmqpAdmin amqpAdmin;

    @Autowired private MockMvc mockMvc;

    @BeforeEach
    void bindParticipantProbes() {
        DirectExchange commands = new DirectExchange(Exchanges.COMMANDS, true, false);
        Queue books = new Queue(BOOKS_PROBE, false, false, false);
        Queue readers = new Queue(READERS_PROBE, false, false, false);
        amqpAdmin.declareExchange(commands);
        amqpAdmin.declareQueue(books);
        amqpAdmin.declareQueue(readers);
        List.of(
                        "books.genre.consolidate",
                        "books.genre.finalize-merge",
                        "books.genre.revert-consolidation")
                .forEach(
                        key ->
                                amqpAdmin.declareBinding(
                                        BindingBuilder.bind(books).to(commands).with(key)));
        amqpAdmin.declareBinding(
                BindingBuilder.bind(readers).to(commands).with("readers.interest.replace-genre"));
        amqpAdmin.purgeQueue(BOOKS_PROBE, false);
        amqpAdmin.purgeQueue(READERS_PROBE, false);
    }

    @Test
    void ensureRepliesDriveTheSagaToCompletion() {
        SagaInstance saga = consolidation.start("Romance", "Thriller");

        assertCommand(BOOKS_PROBE, "ConsolidateGenre", saga);
        reply(saga, "GenreConsolidated", Map.of("movedIsbns", ISBNS));
        assertCommand(READERS_PROBE, "ReplaceGenreInterest", saga);
        reply(saga, "GenreInterestReplaced", Map.of("readersUpdated", 3));
        assertCommand(BOOKS_PROBE, "FinalizeGenreMerge", saga);
        reply(saga, "GenreMergeFinalized", Map.of());

        SagaInstance done = awaitStatus(saga, SagaStatus.COMPLETED);
        assertThat(done.getPayload()).contains("\"booksMoved\":1").contains("\"readersUpdated\":3");
    }

    @Test
    void ensureFailedInterestReplacementIsCompensated() {
        SagaInstance saga = consolidation.start("Infantil", "Thriller");

        assertCommand(BOOKS_PROBE, "ConsolidateGenre", saga);
        reply(saga, "GenreConsolidated", Map.of("movedIsbns", ISBNS));
        assertCommand(READERS_PROBE, "ReplaceGenreInterest", saga);
        reply(
                saga,
                "CommandFailed",
                Map.of("command", "ReplaceGenreInterest", "reason", "database down"));

        MessageEnvelope revert = assertCommand(BOOKS_PROBE, "RevertGenreConsolidation", saga);
        assertThat(revert.payload().get("isbns").get(0).asString()).isEqualTo(ISBNS.get(0));
        reply(saga, "GenreConsolidationReverted", Map.of());

        assertThat(awaitStatus(saga, SagaStatus.COMPENSATED).getFailureReason())
                .isEqualTo("database down");
    }

    @Test
    void ensureRejectedConsolidationEndsCompensated() {
        SagaInstance saga = consolidation.start("Romance", "Poesia");

        assertCommand(BOOKS_PROBE, "ConsolidateGenre", saga);
        reply(saga, "CommandRejected", Map.of("command", "ConsolidateGenre", "reason", "unknown"));

        awaitStatus(saga, SagaStatus.COMPENSATED);
    }

    @Test
    void ensureOutcomeKnownWithinTheWaitIsAnsweredWithConflict() throws Exception {
        CompletableFuture<Void> booksParticipant =
                CompletableFuture.runAsync(
                        () -> {
                            MessageEnvelope command =
                                    codec.read(
                                            rabbitTemplate
                                                    .receive(BOOKS_PROBE, TIMEOUT_MS)
                                                    .getBody());
                            reply(
                                    command.correlationId(),
                                    "CommandRejected",
                                    Map.of("command", "ConsolidateGenre", "reason", "unknown"));
                        });

        mockMvc.perform(
                        post("/api/v1/genres/Romance/consolidation")
                                .with(
                                        jwt().authorities(
                                                        new SimpleGrantedAuthority(
                                                                "ROLE_LIBRARIAN")))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"targetGenreId\":\"Poesia\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value("COMPENSATED"));
        booksParticipant.join();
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
        reply(saga.getSagaId(), type, payload);
    }

    private void reply(String sagaId, String type, Object payload) {
        MessageEnvelope envelope = codec.envelope(type, sagaId, payload, Instant.now());
        rabbitTemplate.send(
                Exchanges.COMMANDS,
                "process.replies",
                MessageBuilder.withBody(codec.write(envelope).getBytes(StandardCharsets.UTF_8))
                        .setMessageId(envelope.messageId())
                        .build());
    }
}
