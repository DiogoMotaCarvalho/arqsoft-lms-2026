package pt.psoft.g1.psoftg1.contracts;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import au.com.dius.pact.core.model.V4Interaction;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import pt.psoft.g1.psoftg1.lostcopy.services.LostCopyData;
import pt.psoft.g1.psoftg1.lostcopy.services.LostCopySaga;
import pt.psoft.g1.psoftg1.sagamanagement.infrastructure.messaging.SagaReplyListener;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaInstance;
import pt.psoft.g1.psoftg1.sagamanagement.repositories.SagaInstanceRepository;
import pt.psoft.g1.psoftg1.sagamanagement.services.SagaDataMapper;
import pt.psoft.g1.psoftg1.sagamanagement.services.SagaMessaging;
import pt.psoft.g1.psoftg1.sagamanagement.services.SagaReplyDispatcher;
import pt.psoft.g1.psoftg1.shared.messaging.IdempotentConsumer;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.ProcessedMessageRepository;
import tools.jackson.databind.json.JsonMapper;

final class LostCopyReplies {

    static final String LENDING = "2025/7";

    static final String COPY = "9782826012092-1";

    static final String ISBN = "9782826012092";

    static final String READER = "2025/3";

    final SagaMessaging messaging = mock(SagaMessaging.class);

    private final SagaInstanceRepository sagaRepository = mock(SagaInstanceRepository.class);

    private final SagaDataMapper dataMapper = new SagaDataMapper(JsonMapper.builder().build());

    private final SagaReplyListener listener;

    LostCopyReplies() {
        MessageCodec codec = new MessageCodec(JsonMapper.builder().build());
        Clock clock = Clock.fixed(Instant.parse("2026-12-29T10:15:30Z"), ZoneOffset.UTC);
        LostCopySaga saga = new LostCopySaga(messaging, sagaRepository, dataMapper, codec);
        listener =
                new SagaReplyListener(
                        new IdempotentConsumer(
                                mock(ProcessedMessageRepository.class), codec, clock),
                        new SagaReplyDispatcher(sagaRepository, List.of(saga), codec));
        doAnswer(
                        invocation -> {
                            invocation
                                    .<SagaInstance>getArgument(0)
                                    .advanceTo(invocation.getArgument(1));
                            return null;
                        })
                .when(messaging)
                .send(any(), anyString(), anyString(), any());
    }

    SagaInstance sagaAt(String step) {
        SagaInstance saga =
                SagaInstance.start(
                        LostCopySaga.TYPE,
                        step,
                        dataMapper.toJson(new LostCopyData(LENDING, COPY, ISBN, READER)));
        when(sagaRepository.findBySagaId(anyString())).thenReturn(Optional.of(saga));
        return saga;
    }

    SagaInstance compensatingAt(String step) {
        SagaInstance saga = sagaAt(step);
        saga.compensate("copy is lost");
        return saga;
    }

    void deliver(List<V4Interaction.AsynchronousMessage> messages) {
        listener.onMessage(new Message(messages.get(0).contentsAsBytes(), new MessageProperties()));
    }
}
