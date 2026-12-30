package pt.psoft.g1.psoftg1.shared.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.ImmediateRequeueAmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitOperations;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class CommandFailureRecovererTest {

    private static final Instant NOW = Instant.parse("2026-12-29T10:15:30Z");

    @Mock private RabbitTemplate rabbitTemplate;

    @Mock private RabbitOperations operations;

    @Spy private MessageCodec codec = new MessageCodec(JsonMapper.builder().build());

    @Spy private Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    @InjectMocks private CommandFailureRecoverer recoverer;

    @Captor private ArgumentCaptor<Message> sent;

    @Test
    void ensureFailedCommandIsAnsweredWithCommandFailedAndDeadLettered() {
        when(rabbitTemplate.invoke(any()))
                .thenAnswer(
                        invocation ->
                                invocation
                                        .<RabbitTemplate.OperationsCallback<?>>getArgument(0)
                                        .doInRabbit(operations));

        assertThatThrownBy(
                        () ->
                                recoverer.recover(
                                        message(Exchanges.COMMANDS),
                                        new IllegalStateException("database down")))
                .hasRootCauseInstanceOf(IllegalStateException.class)
                .hasCauseInstanceOf(AmqpRejectAndDontRequeueException.class);

        verify(operations)
                .send(
                        eq(Exchanges.COMMANDS),
                        eq(CommandFailureRecoverer.REPLIES_KEY),
                        sent.capture());
        MessageEnvelope reply = codec.read(sent.getValue().getBody());
        assertThat(reply.type()).isEqualTo(CommandFailureRecoverer.COMMAND_FAILED);
        assertThat(reply.correlationId()).isEqualTo("saga-1");
        assertThat(reply.payload().get("command").asString()).isEqualTo("ReplaceGenreInterest");
        assertThat(reply.payload().get("reason").asString()).contains("database down");
    }

    @Test
    void ensureFailedEventIsOnlyDeadLettered() {
        assertThatThrownBy(
                        () ->
                                recoverer.recover(
                                        message(Exchanges.EVENTS),
                                        new IllegalStateException("database down")))
                .hasCauseInstanceOf(AmqpRejectAndDontRequeueException.class);

        verify(rabbitTemplate, never()).invoke(any());
    }

    @Test
    void ensureCommandInterruptedByShutdownIsRequeuedWithoutReply() {
        assertThatThrownBy(
                        () ->
                                recoverer.recover(
                                        message(Exchanges.COMMANDS),
                                        new IllegalStateException(
                                                "listener failed", new InterruptedException())))
                .isInstanceOf(ImmediateRequeueAmqpException.class);

        verify(rabbitTemplate, never()).invoke(any());
    }

    private Message message(String exchange) {
        String body =
                codec.write(
                        codec.envelope(
                                "ReplaceGenreInterest",
                                "saga-1",
                                Map.of("sourceGenreId", "Romance"),
                                NOW));
        MessageProperties properties = new MessageProperties();
        properties.setReceivedExchange(exchange);
        return new Message(body.getBytes(StandardCharsets.UTF_8), properties);
    }
}
