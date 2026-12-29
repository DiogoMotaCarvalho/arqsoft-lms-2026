package pt.psoft.g1.psoftg1.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import pt.psoft.g1.psoftg1.shared.messaging.Exchanges;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.MessageEnvelope;
import pt.psoft.g1.psoftg1.shared.messaging.MessagingConfig;
import pt.psoft.g1.psoftg1.usermanagement.infrastructure.messaging.AccountCommandsListener;
import pt.psoft.g1.psoftg1.usermanagement.services.UserService;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(
        properties = {
            "lms.messaging.enabled=true",
            "lms.messaging.outbox.poll-delay-ms=100",
            "spring.rabbitmq.publisher-confirm-type=simple",
            "spring.jpa.hibernate.ddl-auto=create-drop",
            "spring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect",
            "spring.datasource.driver-class-name=org.postgresql.Driver",
            "spring.rabbitmq.listener.simple.auto-startup=true",
            "spring.rabbitmq.listener.simple.default-requeue-rejected=false",
            "spring.rabbitmq.listener.simple.retry.enabled=true",
            "spring.rabbitmq.listener.simple.retry.max-attempts=3",
            "spring.rabbitmq.listener.simple.retry.initial-interval=100ms",
            "spring.rabbitmq.listener.simple.retry.multiplier=2"
        })
@AutoConfigureMockMvc
@DirtiesContext
class MessagingIntegrationTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(20);

    @Container @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @Container @ServiceConnection
    static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:3-management-alpine");

    @Autowired private UserService userService;

    @Autowired private MessageCodec codec;

    @Autowired private RabbitTemplate rabbitTemplate;

    @Autowired private MockMvc mockMvc;

    @Test
    void ensureCreateReaderAccountCommandCreatesAnAccountThatCanLogIn() throws Exception {
        MessageEnvelope command =
                codec.envelope(
                        "CreateReaderAccount",
                        "event-1",
                        Map.of(
                                "username", "joana@gmail.com",
                                "password", "Joaninha123!",
                                "name", "Joana Silva"),
                        Instant.now());

        send(command);
        send(command);

        await().atMost(TIMEOUT).until(() -> userService.usernameExists("joana@gmail.com"));
        mockMvc.perform(
                        post("/api/public/login")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"username\":\"joana@gmail.com\","
                                                + "\"password\":\"Joaninha123!\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void ensureInvalidCommandGoesToTheDeadLetterQueue() {
        send(
                codec.envelope(
                        "CreateReaderAccount",
                        null,
                        Map.of("username", "rui@gmail.com", "password", "weak", "name", "Rui"),
                        Instant.now()));

        Message deadLetter =
                rabbitTemplate.receive(
                        AccountCommandsListener.QUEUE + MessagingConfig.DEAD_LETTER_SUFFIX,
                        TIMEOUT.toMillis());

        assertThat(deadLetter).isNotNull();
    }

    private void send(MessageEnvelope envelope) {
        rabbitTemplate.send(
                Exchanges.COMMANDS,
                AccountCommandsListener.CREATE_READER_ACCOUNT,
                MessageBuilder.withBody(codec.write(envelope).getBytes(StandardCharsets.UTF_8))
                        .setMessageId(envelope.messageId())
                        .build());
    }
}
