package pt.psoft.g1.psoftg1.shared.messaging;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class OutboxRelay {

    private final OutboxRepository outboxRepository;

    private final RabbitTemplate rabbitTemplate;

    private final Clock clock;

    @Value("${lms.messaging.outbox.batch-size:100}")
    private int batchSize;

    @Value("${lms.messaging.outbox.confirm-timeout-ms:5000}")
    private long confirmTimeoutMs;

    @Transactional
    public int relayBatch() {
        List<OutboxMessage> pending = outboxRepository.lockUnpublished(batchSize);
        if (!pending.isEmpty()) {
            publish(pending);
            pending.forEach(row -> row.markPublished(clock.instant()));
        }
        return pending.size();
    }

    private void publish(List<OutboxMessage> pending) {
        rabbitTemplate.invoke(
                operations -> {
                    pending.forEach(
                            row ->
                                    operations.send(
                                            row.getExchange(), row.getRoutingKey(), toAmqp(row)));
                    operations.waitForConfirmsOrDie(confirmTimeoutMs);
                    return pending.size();
                });
    }

    private static Message toAmqp(OutboxMessage row) {
        return MessageBuilder.withBody(row.getEnvelope().getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setContentEncoding(StandardCharsets.UTF_8.name())
                .setMessageId(row.getMessageId())
                .setCorrelationId(row.getCorrelationId())
                .setType(row.getType())
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                .build();
    }
}
