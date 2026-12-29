package pt.psoft.g1.psoftg1.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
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
import pt.psoft.g1.psoftg1.readermanagement.infrastructure.messaging.GenreInterestCommandsListener;
import pt.psoft.g1.psoftg1.readermanagement.model.ReaderDetails;
import pt.psoft.g1.psoftg1.readermanagement.model.ReaderNumber;
import pt.psoft.g1.psoftg1.readermanagement.repositories.ReaderRepository;
import pt.psoft.g1.psoftg1.shared.messaging.Exchanges;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.MessageEnvelope;
import pt.psoft.g1.psoftg1.shared.messaging.MessagingConfig;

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
class GenreInterestIntegrationTest {

    private static final String REPLIES_PROBE = "test.readers-replies-probe";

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
    void bindProbeQueue() {
        Queue replies = new Queue(REPLIES_PROBE, false, false, false);
        DirectExchange commands = new DirectExchange(Exchanges.COMMANDS, true, false);
        amqpAdmin.declareQueue(replies);
        amqpAdmin.declareExchange(commands);
        amqpAdmin.declareBinding(BindingBuilder.bind(replies).to(commands).with("process.replies"));
        amqpAdmin.purgeQueue(REPLIES_PROBE, false);
    }

    @Test
    void ensureEveryReaderInterestMovesToTheTargetGenre() {
        readerRepository.save(reader(1, List.of("Romance", "Fantasia")));
        readerRepository.save(reader(2, List.of("Thriller", "Romance")));

        send("saga-ok", Map.of("sourceGenreId", "Romance", "targetGenreId", "Thriller"));

        MessageEnvelope reply = receive();
        assertThat(reply.type()).isEqualTo("GenreInterestReplaced");
        assertThat(reply.correlationId()).isEqualTo("saga-ok");
        assertThat(reply.payload().get("readersUpdated").asInt()).isEqualTo(2);
        assertThat(readerRepository.findByInterestGenreId("Romance")).isEmpty();
        assertThat(interestsOf(1)).containsExactly("Thriller", "Fantasia");
        assertThat(interestsOf(2)).containsExactly("Thriller");
    }

    @Test
    void ensureCommandThatFailsThreeTimesIsAnsweredWithFailureAndDeadLettered() {
        readerRepository.save(reader(3, List.of("Infantil")));
        Map<String, Object> withoutTarget = new HashMap<>();
        withoutTarget.put("sourceGenreId", "Infantil");
        withoutTarget.put("targetGenreId", null);

        send("saga-failed", withoutTarget);

        MessageEnvelope reply = receive();
        assertThat(reply.type()).isEqualTo("CommandFailed");
        assertThat(reply.correlationId()).isEqualTo("saga-failed");
        assertThat(reply.payload().get("command").asString()).isEqualTo("ReplaceGenreInterest");
        assertThat(
                        rabbitTemplate.receive(
                                GenreInterestCommandsListener.QUEUE
                                        + MessagingConfig.DEAD_LETTER_SUFFIX,
                                TIMEOUT_MS))
                .isNotNull();
        assertThat(interestsOf(3)).containsExactly("Infantil");
    }

    private List<String> interestsOf(int sequence) {
        return readerRepository
                .findByReaderNumber("2025/" + sequence)
                .orElseThrow()
                .getInterestGenreIds();
    }

    private MessageEnvelope receive() {
        Message message = rabbitTemplate.receive(REPLIES_PROBE, TIMEOUT_MS);
        assertThat(message).isNotNull();
        return codec.read(message.getBody());
    }

    private void send(String sagaId, Map<String, Object> payload) {
        MessageEnvelope envelope =
                codec.envelope("ReplaceGenreInterest", sagaId, payload, Instant.now());
        rabbitTemplate.send(
                Exchanges.COMMANDS,
                "readers.interest.replace-genre",
                MessageBuilder.withBody(codec.write(envelope).getBytes(StandardCharsets.UTF_8))
                        .setMessageId(envelope.messageId())
                        .build());
    }

    private static ReaderDetails reader(int sequence, List<String> interests) {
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
                interests);
    }
}
