package pt.psoft.g1.psoftg1.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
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
import pt.psoft.g1.psoftg1.bookmanagement.model.Book;
import pt.psoft.g1.psoftg1.bookmanagement.repositories.BookRepository;
import pt.psoft.g1.psoftg1.genremanagement.repositories.GenreRepository;
import pt.psoft.g1.psoftg1.genremanagement.services.GenreCommand;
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
class GenreConsolidationIntegrationTest {

    private static final String REPLIES_PROBE = "test.books-replies-probe";

    private static final String EVENTS_PROBE = "test.books-genre-events-probe";

    private static final Duration TIMEOUT = Duration.ofSeconds(20);

    @Container @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @Container @ServiceConnection
    static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:3-management-alpine");

    @Autowired private BookRepository bookRepository;

    @Autowired private GenreRepository genreRepository;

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
                BindingBuilder.bind(events).to(eventsExchange).with("books.genre.merged"));
        amqpAdmin.purgeQueue(REPLIES_PROBE, false);
        amqpAdmin.purgeQueue(EVENTS_PROBE, false);
    }

    @Test
    void ensureConsolidationIntoUnknownGenreIsRejected() {
        send("books.genre.consolidate", "ConsolidateGenre", "saga-reject", "Romance", "Poesia");

        MessageEnvelope reply = receive(REPLIES_PROBE);
        assertThat(reply.type()).isEqualTo("CommandRejected");
        assertThat(reply.correlationId()).isEqualTo("saga-reject");
        assertThat(reply.payload().get("command").asString()).isEqualTo("ConsolidateGenre");
        assertThat(genreRepository.findByString("Romance").orElseThrow().isMerged()).isFalse();
    }

    @Test
    void ensureConsolidationIsRevertedCompletely() {
        List<String> infantil = isbnsOf("Infantil");

        send("books.genre.consolidate", "ConsolidateGenre", "saga-revert", "Infantil", "Thriller");

        MessageEnvelope consolidated = receive(REPLIES_PROBE);
        assertThat(consolidated.type()).isEqualTo("GenreConsolidated");
        assertThat(consolidated.payload().get("booksMoved").asInt()).isEqualTo(infantil.size());
        assertThat(isbnsOf("Infantil")).isEmpty();
        assertThat(genreRepository.findByString("Infantil").orElseThrow().getMergedInto())
                .isEqualTo("Thriller");

        send(
                "books.genre.revert-consolidation",
                "RevertGenreConsolidation",
                "saga-revert",
                new GenreCommand("Infantil", "Thriller", infantil));

        MessageEnvelope reverted = receive(REPLIES_PROBE);
        assertThat(reverted.type()).isEqualTo("GenreConsolidationReverted");
        assertThat(isbnsOf("Infantil")).containsExactlyInAnyOrderElementsOf(infantil);
        assertThat(genreRepository.findByString("Infantil").orElseThrow().isMerged()).isFalse();
    }

    @Test
    void ensureFinalizedMergeLeavesNoBookInTheSourceAndAnnouncesIt() {
        List<String> informacao = isbnsOf("Informação");

        send("books.genre.consolidate", "ConsolidateGenre", "saga-merge", "Informação", "Fantasia");
        assertThat(receive(REPLIES_PROBE).type()).isEqualTo("GenreConsolidated");
        send(
                "books.genre.finalize-merge",
                "FinalizeGenreMerge",
                "saga-merge",
                "Informação",
                "Fantasia");

        MessageEnvelope finalized = receive(REPLIES_PROBE);
        assertThat(finalized.type()).isEqualTo("GenreMergeFinalized");
        MessageEnvelope merged = receive(EVENTS_PROBE);
        assertThat(merged.type()).isEqualTo("GenreMerged");
        assertThat(merged.payload().get("targetGenre").asString()).isEqualTo("Fantasia");
        assertThat(genreRepository.findByString("Informação")).isEmpty();
        assertThat(isbnsOf("Fantasia")).containsAll(informacao);
    }

    private List<String> isbnsOf(String genre) {
        return bookRepository.findByGenreName(genre).stream().map(Book::getIsbn).toList();
    }

    private MessageEnvelope receive(String queue) {
        Message message = rabbitTemplate.receive(queue, TIMEOUT.toMillis());
        assertThat(message).isNotNull();
        return codec.read(message.getBody());
    }

    private void send(String key, String type, String sagaId, String source, String target) {
        send(key, type, sagaId, new GenreCommand(source, target, List.of()));
    }

    private void send(String key, String type, String sagaId, GenreCommand command) {
        MessageEnvelope envelope = codec.envelope(type, sagaId, command, Instant.now());
        rabbitTemplate.send(
                Exchanges.COMMANDS,
                key,
                MessageBuilder.withBody(codec.write(envelope).getBytes(StandardCharsets.UTF_8))
                        .setMessageId(envelope.messageId())
                        .build());
    }
}
