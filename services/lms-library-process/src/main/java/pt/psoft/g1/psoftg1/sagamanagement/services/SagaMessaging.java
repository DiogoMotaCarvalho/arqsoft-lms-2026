package pt.psoft.g1.psoftg1.sagamanagement.services;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaInstance;
import pt.psoft.g1.psoftg1.shared.messaging.Outbox;

@Component
@RequiredArgsConstructor
public class SagaMessaging {

    private final Outbox outbox;

    @Transactional(propagation = Propagation.MANDATORY)
    public void send(SagaInstance saga, String command, String routingKey, Object payload) {
        saga.advanceTo(command);
        outbox.sendCommand(routingKey, command, saga.getSagaId(), payload);
    }
}
