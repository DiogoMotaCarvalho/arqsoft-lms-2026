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
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import pt.psoft.g1.psoftg1.readermanagement.model.ReaderDetails;
import pt.psoft.g1.psoftg1.readermanagement.model.ReaderNumber;
import pt.psoft.g1.psoftg1.readermanagement.repositories.ReaderRepository;
import pt.psoft.g1.psoftg1.readermanagement.services.CreateReaderRequest;
import pt.psoft.g1.psoftg1.readermanagement.services.GenreInterestCommand;
import pt.psoft.g1.psoftg1.readermanagement.services.GenreInterestServiceImpl;
import pt.psoft.g1.psoftg1.readermanagement.services.MembershipCommand;
import pt.psoft.g1.psoftg1.readermanagement.services.MembershipServiceImpl;
import pt.psoft.g1.psoftg1.readermanagement.services.ReaderBlockCommand;
import pt.psoft.g1.psoftg1.readermanagement.services.ReaderBlockServiceImpl;
import pt.psoft.g1.psoftg1.readermanagement.services.ReaderServiceImpl;
import pt.psoft.g1.psoftg1.readermanagement.services.UpdateReaderRequest;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.Outbox;
import pt.psoft.g1.psoftg1.shared.messaging.OutboxMessage;
import pt.psoft.g1.psoftg1.shared.messaging.OutboxRepository;
import pt.psoft.g1.psoftg1.shared.repositories.ForbiddenNameRepository;
import pt.psoft.g1.psoftg1.shared.repositories.PhotoRepository;
import tools.jackson.databind.json.JsonMapper;

public class ReadersMessages {

    static final String PACKAGE = "pt.psoft.g1.psoftg1.contracts";

    private static final String USERNAME = "manuel@gmail.com";

    private static final String READER_NUMBER = "2026/7";
    private static final String SAGA_ID = "5d2c7a1e-3b4f-4e8a-9c6d-1f2e3a4b5c6d";

    private final ReaderRepository readerRepository = mock(ReaderRepository.class);

    private final OutboxRepository outboxRepository = mock(OutboxRepository.class);

    private final Outbox outbox =
            new Outbox(
                    outboxRepository,
                    new MessageCodec(JsonMapper.builder().build()),
                    Clock.fixed(Instant.parse("2026-12-29T10:15:30Z"), ZoneOffset.UTC));

    private final ReaderServiceImpl readerService =
            new ReaderServiceImpl(
                    readerRepository,
                    mock(ForbiddenNameRepository.class),
                    mock(PhotoRepository.class),
                    outbox);

    private final MembershipServiceImpl membershipService =
            new MembershipServiceImpl(readerRepository, outbox);

    private final ReaderBlockServiceImpl readerBlockService =
            new ReaderBlockServiceImpl(readerRepository, outbox);

    private final GenreInterestServiceImpl genreInterestService =
            new GenreInterestServiceImpl(readerRepository, outbox);

    @PactVerifyProvider("a ReaderRegistered event")
    public MessageAndMetadata readerRegistered() {
        register();
        return publishedMessage("ReaderRegistered");
    }

    @PactVerifyProvider("a CreateReaderAccount command")
    public MessageAndMetadata createReaderAccount() {
        register();
        return publishedMessage("CreateReaderAccount");
    }

    @PactVerifyProvider("a ReaderUpdated event")
    public MessageAndMetadata readerUpdated() {
        ReaderDetails reader = reader(null);
        ReflectionTestUtils.setField(reader, "version", 1L);
        when(readerRepository.findByUserId(USERNAME)).thenReturn(Optional.of(reader));
        when(readerRepository.saveAndFlush(reader)).thenReturn(reader);
        UpdateReaderRequest request = new UpdateReaderRequest();
        request.setPhoneNumber("929292929");

        readerService.update(USERNAME, request, 1L, null);

        return publishedMessage("ReaderUpdated");
    }

    @PactVerifyProvider("a ReaderStatusChanged event")
    public MessageAndMetadata readerStatusChanged() {
        knownReader(1L);

        membershipService.close("saga-1", new MembershipCommand(READER_NUMBER));

        return publishedMessage("ReaderStatusChanged");
    }

    @PactVerifyProvider("a MembershipClosed reply")
    public MessageAndMetadata membershipClosed() {
        knownReader(1L);

        membershipService.close("saga-1", new MembershipCommand(READER_NUMBER));

        return publishedMessage("MembershipClosed");
    }

    @PactVerifyProvider("a MembershipReopened reply")
    public MessageAndMetadata membershipReopened() {
        knownReader(2L).closeMembership();

        membershipService.reopen("saga-1", new MembershipCommand(READER_NUMBER));

        return publishedMessage("MembershipReopened");
    }

    @PactVerifyProvider("a GenreInterestReplaced reply")
    public MessageAndMetadata genreInterestReplaced() {
        when(readerRepository.findByInterestGenreId("Romance"))
                .thenReturn(List.of(reader(List.of("Romance"))));

        genreInterestService.replaceGenre(SAGA_ID, new GenreInterestCommand("Romance", "Thriller"));

        return publishedMessage("GenreInterestReplaced");
    }

    @PactVerifyProvider("a CommandRejected reply to ReplaceGenreInterest")
    public MessageAndMetadata replaceGenreInterestRejected() {
        genreInterestService.replaceGenre(SAGA_ID, new GenreInterestCommand("Romance", "Romance"));

        return publishedMessage("CommandRejected");
    }

    private ReaderDetails knownReader(long version) {
        ReaderDetails reader =
                new ReaderDetails(
                        new ReaderNumber(2026, 7),
                        USERNAME,
                        "Manuel Coives",
                        "2000-01-01",
                        "919191919",
                        true,
                        false,
                        false,
                        null,
                        null);
        ReflectionTestUtils.setField(reader, "version", version);
        when(readerRepository.findByReaderNumber(READER_NUMBER)).thenReturn(Optional.of(reader));
        when(readerRepository.saveAndFlush(reader)).thenReturn(reader);
        return reader;
    }

    @PactVerifyProvider("a ReaderBlocked reply")
    public MessageAndMetadata readerBlocked() {
        knownReader(1L);

        readerBlockService.block(SAGA_ID, new ReaderBlockCommand(READER_NUMBER));

        return publishedMessage("ReaderBlocked");
    }

    private void register() {
        when(readerRepository.findByUserId(USERNAME)).thenReturn(Optional.empty());
        when(readerRepository.nextReaderSequence()).thenReturn(7);
        when(readerRepository.saveAndFlush(any(ReaderDetails.class)))
                .thenAnswer(call -> call.getArgument(0));
        CreateReaderRequest request = new CreateReaderRequest();
        request.setUsername(USERNAME);
        request.setPassword("Manuelino123!");
        request.setFullName("Manuel Coives");
        request.setBirthDate("2000-01-01");
        request.setPhoneNumber("919191919");
        request.setGdpr(true);

        readerService.create(request, null);
    }

    private static ReaderDetails reader(List<String> interests) {
        return new ReaderDetails(
                new ReaderNumber(7),
                USERNAME,
                "Manuel Coives",
                "2000-01-01",
                "919191919",
                true,
                false,
                false,
                null,
                interests);
    }

    private MessageAndMetadata publishedMessage(String type) {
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
