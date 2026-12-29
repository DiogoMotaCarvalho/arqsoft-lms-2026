package pt.psoft.g1.psoftg1.contracts;

import static org.mockito.ArgumentMatchers.anyString;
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
import pt.psoft.g1.psoftg1.membershipclosure.services.MembershipClosureData;
import pt.psoft.g1.psoftg1.membershipclosure.services.MembershipClosureSaga;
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

final class ClosureReplyConsumer {

    static final String READER_NUMBER = "2026/7";

    static final String USER_ID = "manuel@gmail.com";

    private final SagaMessaging messaging = mock(SagaMessaging.class);

    private final SagaInstanceRepository sagaRepository = mock(SagaInstanceRepository.class);

    private final SagaDataMapper dataMapper = new SagaDataMapper(JsonMapper.builder().build());

    private final SagaReplyListener listener;

    ClosureReplyConsumer() {
        MessageCodec codec = new MessageCodec(JsonMapper.builder().build());
        Clock clock = Clock.fixed(Instant.parse("2026-12-29T10:15:30Z"), ZoneOffset.UTC);
        MembershipClosureSaga saga =
                new MembershipClosureSaga(messaging, sagaRepository, dataMapper, codec);
        listener =
                new SagaReplyListener(
                        new IdempotentConsumer(
                                mock(ProcessedMessageRepository.class), codec, clock),
                        new SagaReplyDispatcher(sagaRepository, List.of(saga), codec));
    }

    SagaInstance sagaAt(String step, String userId) {
        SagaInstance saga =
                SagaInstance.start(
                        MembershipClosureSaga.TYPE,
                        step,
                        dataMapper.toJson(
                                new MembershipClosureData(READER_NUMBER, userId, List.of())));
        when(sagaRepository.findBySagaId(anyString())).thenReturn(Optional.of(saga));
        return saga;
    }

    SagaInstance compensatingAt(String step) {
        SagaInstance saga = sagaAt(step, USER_ID);
        saga.compensate("database down");
        return saga;
    }

    void deliver(List<V4Interaction.AsynchronousMessage> messages) {
        listener.onMessage(new Message(messages.get(0).contentsAsBytes(), new MessageProperties()));
    }

    SagaMessaging messaging() {
        return messaging;
    }

    SagaDataMapper dataMapper() {
        return dataMapper;
    }
}
