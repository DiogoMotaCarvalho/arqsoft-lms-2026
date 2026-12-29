package pt.psoft.g1.psoftg1.sagamanagement.services;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaInstance;
import pt.psoft.g1.psoftg1.sagamanagement.repositories.SagaInstanceRepository;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.MessageEnvelope;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class SagaReplyDispatcherTest {

    private static final String TYPE = "GenreConsolidation";

    @Mock private SagaInstanceRepository sagaRepository;

    @Mock private SagaDefinition definition;

    private final MessageCodec codec = new MessageCodec(JsonMapper.builder().build());

    private SagaReplyDispatcher dispatcher;

    private SagaInstance saga;

    @BeforeEach
    void setUp() {
        lenient().when(definition.type()).thenReturn(TYPE);
        dispatcher = new SagaReplyDispatcher(sagaRepository, List.of(definition), codec);
        saga = SagaInstance.start(TYPE, "ConsolidateGenre", "{}");
    }

    @Test
    void ensureSuccessReplyIsHandedToTheDefinitionAndTheSagaIsSaved() {
        MessageEnvelope reply = reply("GenreConsolidated", Map.of("movedIsbns", List.of()));
        when(sagaRepository.findBySagaId(saga.getSagaId())).thenReturn(Optional.of(saga));

        dispatcher.dispatch(reply);

        verify(definition).onReply(saga, reply);
        verify(sagaRepository).save(saga);
    }

    @Test
    void ensureRejectionIsHandedToTheDefinitionAsAFailure() {
        MessageEnvelope reply =
                reply(
                        SagaReplies.REJECTED,
                        Map.of("command", "ConsolidateGenre", "reason", "unknown genre"));
        when(sagaRepository.findBySagaId(saga.getSagaId())).thenReturn(Optional.of(saga));

        dispatcher.dispatch(reply);

        verify(definition)
                .onFailure(saga, new CommandFailure("ConsolidateGenre", "unknown genre"));
    }

    @Test
    void ensureTechnicalFailureIsHandedToTheDefinitionAsAFailure() {
        MessageEnvelope reply =
                reply(SagaReplies.FAILED, Map.of("command", "ConsolidateGenre", "reason", "down"));
        when(sagaRepository.findBySagaId(saga.getSagaId())).thenReturn(Optional.of(saga));

        dispatcher.dispatch(reply);

        verify(definition).onFailure(saga, new CommandFailure("ConsolidateGenre", "down"));
    }

    @Test
    void ensureReplyForFinishedSagaIsIgnored() {
        saga.complete();
        MessageEnvelope reply = reply("GenreMergeFinalized", Map.of());
        when(sagaRepository.findBySagaId(saga.getSagaId())).thenReturn(Optional.of(saga));

        dispatcher.dispatch(reply);

        verify(definition, never()).onReply(any(), any());
        verify(sagaRepository, never()).save(any());
    }

    @Test
    void ensureReplyForUnknownSagaIsIgnored() {
        MessageEnvelope reply = reply("GenreMergeFinalized", Map.of());
        when(sagaRepository.findBySagaId(saga.getSagaId())).thenReturn(Optional.empty());

        dispatcher.dispatch(reply);

        verify(definition, never()).onReply(any(), any());
    }

    private MessageEnvelope reply(String type, Object payload) {
        return codec.envelope(type, saga.getSagaId(), payload, Instant.now());
    }
}
