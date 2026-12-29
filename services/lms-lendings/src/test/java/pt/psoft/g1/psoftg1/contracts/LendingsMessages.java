package pt.psoft.g1.psoftg1.contracts;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import au.com.dius.pact.provider.MessageAndMetadata;
import au.com.dius.pact.provider.PactVerifyProvider;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.mockito.ArgumentCaptor;
import pt.psoft.g1.psoftg1.lendingmanagement.infrastructure.messaging.LendingEventsOutboxWriter;
import pt.psoft.g1.psoftg1.lendingmanagement.model.Lending;
import pt.psoft.g1.psoftg1.lendingmanagement.model.events.LendingEvent;
import pt.psoft.g1.psoftg1.lendingmanagement.model.events.LendingEventType;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.CopyReplica;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.CopyStatus;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.MembershipStatus;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.ReaderReplica;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.LendingRepository;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.ReaderReplicaRepository;
import pt.psoft.g1.psoftg1.lendingmanagement.services.LendingSuspensionCommand;
import pt.psoft.g1.psoftg1.lendingmanagement.services.LendingSuspensionServiceImpl;
import pt.psoft.g1.psoftg1.lendingmanagement.services.LostLendingCommand;
import pt.psoft.g1.psoftg1.lendingmanagement.services.LostLendingServiceImpl;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.Outbox;
import pt.psoft.g1.psoftg1.shared.messaging.OutboxMessage;
import pt.psoft.g1.psoftg1.shared.messaging.OutboxRepository;
import tools.jackson.databind.json.JsonMapper;

public class LendingsMessages {

    static final String PACKAGE = "pt.psoft.g1.psoftg1.contracts";

    private static final LocalDate START = LocalDate.of(2026, 12, 1);

    private static final String READER_NUMBER = "2026/7";

    private static final String SAGA_ID = "5d2c7a1e-3b4f-4e8a-9c6d-1f2e3a4b5c6d";

    private final OutboxRepository outboxRepository = mock(OutboxRepository.class);

    private final ReaderReplicaRepository readerReplicaRepository =
            mock(ReaderReplicaRepository.class);

    private final LendingRepository lendingRepository = mock(LendingRepository.class);

    private final Outbox outbox =
            new Outbox(
                    outboxRepository,
                    new MessageCodec(JsonMapper.builder().build()),
                    Clock.fixed(Instant.parse("2026-12-29T10:15:30Z"), ZoneOffset.UTC));

    private final LendingEventsOutboxWriter writer = new LendingEventsOutboxWriter(outbox);

    private final LendingSuspensionServiceImpl suspensions =
            new LendingSuspensionServiceImpl(readerReplicaRepository, lendingRepository, outbox);

    private final LostLendingServiceImpl lostLendingService =
            new LostLendingServiceImpl(lendingRepository, outbox);

    @PactVerifyProvider("a LendingCreated event")
    public MessageAndMetadata lendingCreated() {
        writer.on(event(LendingEventType.CREATED, null));
        return publishedMessage();
    }

    @PactVerifyProvider("a LendingReturned event")
    public MessageAndMetadata lendingReturned() {
        writer.on(event(LendingEventType.RETURNED, START.plusDays(10)));
        return publishedMessage();
    }

    @PactVerifyProvider("a LendingSuspended reply")
    public MessageAndMetadata lendingSuspended() {
        knownReader();
        when(lendingRepository.listOutstandingByReaderNumber(READER_NUMBER)).thenReturn(List.of());

        suspensions.suspend("saga-1", new LendingSuspensionCommand(READER_NUMBER));

        return publishedMessage();
    }

    @PactVerifyProvider("a LendingSuspensionRejected reply")
    public MessageAndMetadata lendingSuspensionRejected() {
        knownReader();
        Lending lending = mock(Lending.class);
        when(lending.getLendingNumber()).thenReturn("2026/10");
        when(lendingRepository.listOutstandingByReaderNumber(READER_NUMBER))
                .thenReturn(List.of(lending));

        suspensions.suspend("saga-1", new LendingSuspensionCommand(READER_NUMBER));

        return publishedMessage();
    }

    @PactVerifyProvider("a LendingResumed reply")
    public MessageAndMetadata lendingResumed() {
        knownReader();

        suspensions.resume("saga-1", new LendingSuspensionCommand(READER_NUMBER));

        return publishedMessage();
    }

    private void knownReader() {
        when(readerReplicaRepository.findByReaderNumberForUpdate(READER_NUMBER))
                .thenReturn(
                        Optional.of(
                                new ReaderReplica(
                                        READER_NUMBER,
                                        "manuel@gmail.com",
                                        "919191919",
                                        MembershipStatus.ACTIVE)));
    }

    private static LendingEvent event(LendingEventType type, LocalDate returnedDate) {
        return new LendingEvent(
                type,
                "2026/1",
                "manuel@gmail.com",
                "919191919",
                "2026/5",
                "9782826012092-1",
                "9782826012092",
                START,
                START.plusDays(15),
                returnedDate);
    }

    @PactVerifyProvider("a LendingClosedAsLost reply")
    public MessageAndMetadata lendingClosedAsLost() {
        givenTheLending(activeLending());

        lostLendingService.closeAsLost(SAGA_ID, new LostLendingCommand("2025/7"));

        return publishedMessage();
    }

    @PactVerifyProvider("a LendingReopened reply")
    public MessageAndMetadata lendingReopened() {
        Lending lending = activeLending();
        lending.closeAsLost();
        givenTheLending(lending);

        lostLendingService.reopen(SAGA_ID, new LostLendingCommand("2025/7"));

        return publishedMessage();
    }

    @PactVerifyProvider("a CommandRejected reply to CloseLendingAsLost")
    public MessageAndMetadata closeLendingAsLostRejected() {
        when(lendingRepository.findByLendingNumber("2025/7")).thenReturn(Optional.empty());

        lostLendingService.closeAsLost(SAGA_ID, new LostLendingCommand("2025/7"));

        return publishedMessage();
    }

    private void givenTheLending(Lending lending) {
        when(lendingRepository.findByLendingNumber("2025/7")).thenReturn(Optional.of(lending));
        when(lendingRepository.save(lending)).thenReturn(lending);
    }

    private static Lending activeLending() {
        return Lending.newBootstrappingLending(
                new CopyReplica(
                        "9782826012092-1", "9782826012092", "O Inspetor Max", CopyStatus.LENT),
                new ReaderReplica("2025/3", "ana@gmail.com", "919191919", MembershipStatus.ACTIVE),
                2025,
                7,
                START,
                null,
                15,
                200);
    }

    private MessageAndMetadata publishedMessage() {
        ArgumentCaptor<OutboxMessage> saved = ArgumentCaptor.forClass(OutboxMessage.class);
        verify(outboxRepository).save(saved.capture());
        OutboxMessage message = saved.getValue();
        return new MessageAndMetadata(
                message.getEnvelope().getBytes(StandardCharsets.UTF_8),
                Map.of(
                        "exchange", message.getExchange(),
                        "routingKey", message.getRoutingKey(),
                        "contentType", "application/json"));
    }
}
