package pt.psoft.g1.psoftg1.sagamanagement.services;

import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaInstance;
import pt.psoft.g1.psoftg1.sagamanagement.repositories.SagaInstanceRepository;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.MessageEnvelope;

@Service
@RequiredArgsConstructor
public class SagaReplyDispatcher {

    private static final Logger LOG = LoggerFactory.getLogger(SagaReplyDispatcher.class);

    private final SagaInstanceRepository sagaRepository;

    private final List<SagaDefinition> definitions;

    private final MessageCodec codec;

    @Transactional
    public void dispatch(MessageEnvelope reply) {
        Optional<SagaInstance> saga =
                sagaRepository
                        .findBySagaId(reply.correlationId())
                        .filter(found -> !found.isFinished());
        if (saga.isPresent()) {
            apply(saga.get(), reply);
            sagaRepository.save(saga.get());
        } else {
            LOG.info(
                    "Ignored reply {} for saga {}, which is unknown or finished",
                    reply.type(),
                    reply.correlationId());
        }
    }

    private void apply(SagaInstance saga, MessageEnvelope reply) {
        SagaDefinition definition = definitionOf(saga.getType());
        switch (reply.type()) {
            case SagaReplies.REJECTED, SagaReplies.FAILED ->
                    definition.onFailure(saga, codec.payload(reply, CommandFailure.class));
            default -> definition.onReply(saga, reply);
        }
    }

    private SagaDefinition definitionOf(String type) {
        return definitions.stream()
                .filter(definition -> definition.type().equals(type))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No saga definition for " + type));
    }
}
