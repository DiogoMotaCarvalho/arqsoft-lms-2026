package pt.psoft.g1.psoftg1.contracts;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import au.com.dius.pact.provider.MessageAndMetadata;
import au.com.dius.pact.provider.PactVerifyProvider;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import org.mockito.ArgumentCaptor;
import pt.psoft.g1.psoftg1.lostcopy.services.LostCopySaga;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaInstance;
import pt.psoft.g1.psoftg1.sagamanagement.repositories.SagaInstanceRepository;
import pt.psoft.g1.psoftg1.sagamanagement.services.CommandFailure;
import pt.psoft.g1.psoftg1.sagamanagement.services.SagaDataMapper;
import pt.psoft.g1.psoftg1.sagamanagement.services.SagaMessaging;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.MessageEnvelope;
import pt.psoft.g1.psoftg1.shared.messaging.Outbox;
import pt.psoft.g1.psoftg1.shared.messaging.OutboxMessage;
import pt.psoft.g1.psoftg1.shared.messaging.OutboxRepository;
import tools.jackson.databind.json.JsonMapper;

public class LibraryProcessMessages {

    static final String PACKAGE = "pt.psoft.g1.psoftg1.contracts";

    private static final Map<String, Object> CLOSED =
            Map.of(
                    "lendingNumber", "2025/7",
                    "copyId", "9782826012092-1",
                    "isbn", "9782826012092",
                    "readerNumber", "2025/3");

    private final OutboxRepository outboxRepository = mock(OutboxRepository.class);

    private final SagaInstanceRepository sagaRepository = mock(SagaInstanceRepository.class);

    private final MessageCodec codec = new MessageCodec(JsonMapper.builder().build());

    private final Clock clock = Clock.fixed(Instant.parse("2026-12-29T10:15:30Z"), ZoneOffset.UTC);

    private final LostCopySaga lostCopy =
            new LostCopySaga(
                    new SagaMessaging(new Outbox(outboxRepository, codec, clock)),
                    sagaRepository,
                    new SagaDataMapper(JsonMapper.builder().build()),
                    codec);

    @PactVerifyProvider("a CloseLendingAsLost command")
    public MessageAndMetadata closeLendingAsLost() {
        started();
        return sentCommand("CloseLendingAsLost");
    }

    @PactVerifyProvider("a MarkCopyLost command")
    public MessageAndMetadata markCopyLost() {
        closed();
        return sentCommand("MarkCopyLost");
    }

    @PactVerifyProvider("a BlockReader command")
    public MessageAndMetadata blockReader() {
        SagaInstance saga = closed();
        lostCopy.onReply(saga, reply("CopyMarkedLost", Map.of("copyId", "9782826012092-1")));
        return sentCommand("BlockReader");
    }

    @PactVerifyProvider("a RestoreLostCopy command")
    public MessageAndMetadata restoreLostCopy() {
        SagaInstance saga = closed();
        lostCopy.onReply(saga, reply("CopyMarkedLost", Map.of("copyId", "9782826012092-1")));
        lostCopy.onFailure(saga, new CommandFailure("BlockReader", "database down"));
        return sentCommand("RestoreLostCopy");
    }

    @PactVerifyProvider("a ReopenLending command")
    public MessageAndMetadata reopenLending() {
        SagaInstance saga = closed();
        lostCopy.onFailure(saga, new CommandFailure("MarkCopyLost", "copy is lost"));
        return sentCommand("ReopenLending");
    }

    private SagaInstance started() {
        when(sagaRepository.save(any())).thenAnswer(call -> call.getArgument(0));
        return lostCopy.start("2025/7");
    }

    private SagaInstance closed() {
        SagaInstance saga = started();
        lostCopy.onReply(saga, reply("LendingClosedAsLost", CLOSED));
        return saga;
    }

    private MessageEnvelope reply(String type, Object payload) {
        return codec.envelope(type, "saga", payload, clock.instant());
    }

    private MessageAndMetadata sentCommand(String type) {
        ArgumentCaptor<OutboxMessage> saved = ArgumentCaptor.forClass(OutboxMessage.class);
        verify(outboxRepository, atLeastOnce()).save(saved.capture());
        OutboxMessage message =
                saved.getAllValues().stream()
                        .filter(candidate -> candidate.getType().equals(type))
                        .findFirst()
                        .orElseThrow();
        return new MessageAndMetadata(
                message.getEnvelope().getBytes(StandardCharsets.UTF_8),
                Map.of(
                        "exchange", message.getExchange(),
                        "routingKey", message.getRoutingKey(),
                        "contentType", "application/json"));
    }
}
