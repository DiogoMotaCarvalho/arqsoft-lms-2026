package pt.psoft.g1.psoftg1.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
class AccountStatusIntegrationTest {

    private static final String REPLIES_PROBE = "test.authnusers-replies-probe";

    private static final long TIMEOUT_MS = Duration.ofSeconds(20).toMillis();

    @Container @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @Container @ServiceConnection
    static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:3-management-alpine");

    @Autowired private UserService userService;

    @Autowired private MessageCodec codec;

    @Autowired private RabbitTemplate rabbitTemplate;

    @Autowired private AmqpAdmin amqpAdmin;

    @Autowired private MockMvc mockMvc;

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
    void ensureDisabledAccountCannotLogIn() throws Exception {
        userService.createReaderAccount("ana@gmail.com", "Anabela123!", "Ana Silva");

        send("saga-ok", "ana@gmail.com");

        MessageEnvelope reply = receive();
        assertThat(reply.type()).isEqualTo("UserDisabled");
        assertThat(reply.correlationId()).isEqualTo("saga-ok");
        assertThat(reply.payload().get("username").asString()).isEqualTo("ana@gmail.com");
        mockMvc.perform(
                        post("/api/public/login")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"username\":\"ana@gmail.com\","
                                                + "\"password\":\"Anabela123!\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void ensureUnknownAccountIsRejected() {
        send("saga-unknown", "nobody@gmail.com");

        MessageEnvelope reply = receive();
        assertThat(reply.type()).isEqualTo("CommandRejected");
        assertThat(reply.payload().get("command").asString()).isEqualTo("DisableUser");
    }

    private MessageEnvelope receive() {
        Message message = rabbitTemplate.receive(REPLIES_PROBE, TIMEOUT_MS);
        assertThat(message).isNotNull();
        return codec.read(message.getBody());
    }

    private void send(String sagaId, String username) {
        MessageEnvelope envelope =
                codec.envelope("DisableUser", sagaId, Map.of("username", username), Instant.now());
        rabbitTemplate.send(
                Exchanges.COMMANDS,
                "users.account.disable",
                MessageBuilder.withBody(codec.write(envelope).getBytes(StandardCharsets.UTF_8))
                        .setMessageId(envelope.messageId())
                        .build());
    }
}
