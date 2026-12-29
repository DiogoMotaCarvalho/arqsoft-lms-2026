package pt.psoft.g1.psoftg1.sagamanagement.infrastructure.messaging;

import lombok.RequiredArgsConstructor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import pt.psoft.g1.psoftg1.sagamanagement.services.SagaReplies;
import pt.psoft.g1.psoftg1.sagamanagement.services.SagaReplyDispatcher;
import pt.psoft.g1.psoftg1.shared.messaging.IdempotentConsumer;

@Component
@RequiredArgsConstructor
public class SagaReplyListener {

    private final IdempotentConsumer idempotentConsumer;

    private final SagaReplyDispatcher dispatcher;

    @RabbitListener(queues = SagaReplies.QUEUE)
    public void onMessage(Message message) {
        idempotentConsumer.consume(message.getBody(), dispatcher::dispatch);
    }
}
