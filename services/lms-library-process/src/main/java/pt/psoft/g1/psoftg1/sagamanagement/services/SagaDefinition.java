package pt.psoft.g1.psoftg1.sagamanagement.services;

import pt.psoft.g1.psoftg1.sagamanagement.model.SagaInstance;
import pt.psoft.g1.psoftg1.shared.messaging.MessageEnvelope;

public interface SagaDefinition {

    String type();

    void onReply(SagaInstance saga, MessageEnvelope reply);

    void onFailure(SagaInstance saga, CommandFailure failure);
}
