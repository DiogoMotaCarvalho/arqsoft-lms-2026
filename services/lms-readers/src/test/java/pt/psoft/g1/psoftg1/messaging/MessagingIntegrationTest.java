package pt.psoft.g1.psoftg1.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Message;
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
import pt.psoft.g1.psoftg1.readermanagement.model.ReaderDetails;
import pt.psoft.g1.psoftg1.readermanagement.services.CreateReaderRequest;
import pt.psoft.g1.psoftg1.readermanagement.services.ReaderService;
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
            "spring.rabbitmq.publisher-confirm-type=simple"
        })
@DirtiesContext
class MessagingIntegrationTest {

    private static final String EVENTS_PROBE = "test.readers-events-probe";

    private static final String COMMANDS_PROBE = "test.readers-commands-probe";

    private static final long TIMEOUT_MS = Duration.ofSeconds(20).toMillis();

    @Container @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @Container @ServiceConnection
    static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:3-management-alpine");

    @Autowired private ReaderService readerService;

    @Autowired private MessageCodec codec;

    @Autowired private RabbitTemplate rabbitTemplate;

    @Autowired private AmqpAdmin amqpAdmin;

    @BeforeEach
    void bindProbeQueues() {
        Queue events = new Queue(EVENTS_PROBE, false, false, false);
        Queue commands = new Queue(COMMANDS_PROBE, false, false, false);
        TopicExchange eventsExchange = new TopicExchange(Exchanges.EVENTS, true, false);
        DirectExchange commandsExchange = new DirectExchange(Exchanges.COMMANDS, true, false);
        amqpAdmin.declareQueue(events);
        amqpAdmin.declareQueue(commands);
        amqpAdmin.declareExchange(eventsExchange);
        amqpAdmin.declareExchange(commandsExchange);
        amqpAdmin.declareBinding(
                BindingBuilder.bind(events).to(eventsExchange).with("readers.reader.*"));
        amqpAdmin.declareBinding(
                BindingBuilder.bind(commands).to(commandsExchange).with("users.account.create"));
    }

    @Test
    void ensureRegistrationPublishesTheReaderAndRequestsItsAccount() {
        ReaderDetails reader = readerService.create(registration(), null);

        MessageEnvelope registered = codec.read(receive(EVENTS_PROBE).getBody());
        MessageEnvelope command = codec.read(receive(COMMANDS_PROBE).getBody());

        assertThat(registered.type()).isEqualTo("ReaderRegistered");
        assertThat(registered.payload().get("readerNumber").asString())
                .isEqualTo(reader.getReaderNumber());
        assertThat(registered.payload().get("status").asString()).isEqualTo("ACTIVE");
        assertThat(command.type()).isEqualTo("CreateReaderAccount");
        assertThat(command.correlationId()).isEqualTo(registered.messageId());
        assertThat(command.payload().get("username").asString()).isEqualTo("joana@gmail.com");
        assertThat(command.payload().get("password").asString()).isEqualTo("Joaninha123!");
    }

    private Message receive(String queue) {
        Message message = rabbitTemplate.receive(queue, TIMEOUT_MS);
        assertThat(message).isNotNull();
        return message;
    }

    private static CreateReaderRequest registration() {
        CreateReaderRequest request = new CreateReaderRequest();
        request.setUsername("joana@gmail.com");
        request.setPassword("Joaninha123!");
        request.setFullName("Joana Silva");
        request.setBirthDate("2000-01-01");
        request.setPhoneNumber("929292929");
        request.setGdpr(true);
        return request;
    }
}
