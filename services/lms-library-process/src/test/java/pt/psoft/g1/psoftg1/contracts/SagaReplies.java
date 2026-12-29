package pt.psoft.g1.psoftg1.contracts;

import static pt.psoft.g1.psoftg1.genreconsolidation.services.GenreConsolidationMessages.*;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import pt.psoft.g1.psoftg1.genreconsolidation.services.GenreConsolidationData;
import pt.psoft.g1.psoftg1.genreconsolidation.services.GenreConsolidationSaga;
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

final class SagaReplies {

    static final String SOURCE = "Romance";

    static final String TARGET = "Thriller";

    static final String ISBN = "9782826012092";

    static final SagaDataMapper DATA = new SagaDataMapper(JsonMapper.builder().build());

    private SagaReplies() {}

    static SagaReplyListener listener(
            ProcessedMessageRepository processedMessages,
            SagaInstanceRepository sagaRepository,
            SagaMessaging messaging) {
        MessageCodec codec = new MessageCodec(JsonMapper.builder().build());
        Clock clock = Clock.fixed(Instant.parse("2026-12-29T10:15:30Z"), ZoneOffset.UTC);
        GenreConsolidationSaga saga =
                new GenreConsolidationSaga(messaging, sagaRepository, DATA, codec);
        return new SagaReplyListener(
                new IdempotentConsumer(processedMessages, codec, clock),
                new SagaReplyDispatcher(sagaRepository, List.of(saga), codec));
    }

    static SagaInstance sagaAt(String step) {
        GenreConsolidationData data =
                GenreConsolidationData.of(SOURCE, TARGET).withMovedIsbns(List.of(ISBN));
        SagaInstance saga =
                SagaInstance.start(
                        GenreConsolidationSaga.TYPE, CONSOLIDATE_GENRE, DATA.toJson(data));
        saga.advanceTo(step);
        return saga;
    }

    static SagaInstance compensatingAt(String step) {
        SagaInstance saga = sagaAt(REPLACE_GENRE_INTEREST);
        saga.compensate("Readers could not be updated");
        saga.advanceTo(step);
        return saga;
    }

    static Message amqpMessage(byte[] body) {
        return new Message(body, new MessageProperties());
    }
}
