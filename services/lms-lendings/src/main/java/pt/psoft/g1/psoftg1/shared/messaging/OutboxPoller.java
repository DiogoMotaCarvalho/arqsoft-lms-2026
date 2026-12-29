package pt.psoft.g1.psoftg1.shared.messaging;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "lms.messaging.enabled", havingValue = "true", matchIfMissing = true)
public class OutboxPoller {

    private static final Logger LOG = LoggerFactory.getLogger(OutboxPoller.class);

    private final OutboxRelay relay;

    @Scheduled(fixedDelayString = "${lms.messaging.outbox.poll-delay-ms:500}")
    public void poll() {
        try {
            relay.relayBatch();
        } catch (AmqpException e) {
            LOG.warn("Outbox relay failed, messages stay pending: {}", e.getMessage());
        }
    }
}
