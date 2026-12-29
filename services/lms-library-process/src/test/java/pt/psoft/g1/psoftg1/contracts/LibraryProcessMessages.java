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
import pt.psoft.g1.psoftg1.membershipclosure.services.MembershipClosureSaga;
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

    private static final String READER_NUMBER = "2026/7";

    private final OutboxRepository outboxRepository = mock(OutboxRepository.class);

    private final SagaInstanceRepository sagaRepository = mock(SagaInstanceRepository.class);

    private final MessageCodec codec = new MessageCodec(JsonMapper.builder().build());

    private final MembershipClosureSaga closure =
            new MembershipClosureSaga(
                    new SagaMessaging(
                            new Outbox(
                                    outboxRepository,
                                    codec,
                                    Clock.fixed(
                                            Instant.parse("2026-12-29T10:15:30Z"),
                                            ZoneOffset.UTC))),
                    sagaRepository,
                    new SagaDataMapper(JsonMapper.builder().build()),
                    codec);

    @PactVerifyProvider("a SuspendLending command")
    public MessageAndMetadata suspendLending() {
        start();
        return sentMessage("SuspendLending");
    }

    @PactVerifyProvider("a CloseMembership command")
    public MessageAndMetadata closeMembership() {
        SagaInstance saga = start();
        closure.onReply(saga, reply(saga, "LendingSuspended", Map.of()));
        return sentMessage("CloseMembership");
    }

    @PactVerifyProvider("a DisableUser command")
    public MessageAndMetadata disableUser() {
        closedMembership();
        return sentMessage("DisableUser");
    }

    @PactVerifyProvider("a ReopenMembership command")
    public MessageAndMetadata reopenMembership() {
        SagaInstance saga = closedMembership();
        closure.onFailure(saga, new CommandFailure("DisableUser", "database down"));
        return sentMessage("ReopenMembership");
    }

    @PactVerifyProvider("a ResumeLending command")
    public MessageAndMetadata resumeLending() {
        SagaInstance saga = start();
        closure.onReply(saga, reply(saga, "LendingSuspended", Map.of()));
        closure.onFailure(saga, new CommandFailure("CloseMembership", "database down"));
        return sentMessage("ResumeLending");
    }

    private SagaInstance start() {
        when(sagaRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        return closure.start(READER_NUMBER);
    }

    private SagaInstance closedMembership() {
        SagaInstance saga = start();
        closure.onReply(saga, reply(saga, "LendingSuspended", Map.of()));
        closure.onReply(
                saga,
                reply(
                        saga,
                        "MembershipClosed",
                        Map.of("readerNumber", READER_NUMBER, "userId", "manuel@gmail.com")));
        return saga;
    }

    private MessageEnvelope reply(SagaInstance saga, String type, Object payload) {
        return codec.envelope(type, saga.getSagaId(), payload, Instant.now());
    }

    private MessageAndMetadata sentMessage(String type) {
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
