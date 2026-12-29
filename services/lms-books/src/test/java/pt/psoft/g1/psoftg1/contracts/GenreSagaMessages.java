package pt.psoft.g1.psoftg1.contracts;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import au.com.dius.pact.provider.MessageAndMetadata;
import au.com.dius.pact.provider.PactVerifyProvider;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import pt.psoft.g1.psoftg1.bookmanagement.model.Book;
import pt.psoft.g1.psoftg1.bookmanagement.repositories.BookRepository;
import pt.psoft.g1.psoftg1.bookmanagement.services.BookAnnouncer;
import pt.psoft.g1.psoftg1.genremanagement.model.Genre;
import pt.psoft.g1.psoftg1.genremanagement.repositories.GenreRepository;
import pt.psoft.g1.psoftg1.genremanagement.services.GenreCommand;
import pt.psoft.g1.psoftg1.genremanagement.services.GenreConsolidationServiceImpl;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.Outbox;
import pt.psoft.g1.psoftg1.shared.messaging.OutboxRepository;
import tools.jackson.databind.json.JsonMapper;

public class GenreSagaMessages {

    private static final String SAGA_ID = "5d2c7a1e-3b4f-4e8a-9c6d-1f2e3a4b5c6d";

    private static final String SOURCE = "Romance";

    private static final String TARGET = "Thriller";

    private final GenreRepository genreRepository = mock(GenreRepository.class);

    private final BookRepository bookRepository = mock(BookRepository.class);

    private final OutboxRepository outboxRepository = mock(OutboxRepository.class);

    private final Genre source = new Genre(SOURCE);

    private final Genre target = new Genre(TARGET);

    private final GenreConsolidationServiceImpl consolidationService;

    public GenreSagaMessages() {
        Outbox outbox =
                new Outbox(
                        outboxRepository,
                        new MessageCodec(JsonMapper.builder().build()),
                        Clock.fixed(Instant.parse("2026-12-29T10:15:30Z"), ZoneOffset.UTC));
        consolidationService =
                new GenreConsolidationServiceImpl(
                        genreRepository,
                        bookRepository,
                        outbox,
                        new BookAnnouncer(outbox, mock(EntityManager.class)));
    }

    @PactVerifyProvider("a GenreConsolidated reply")
    public MessageAndMetadata genreConsolidated() {
        givenTheGenres();
        when(bookRepository.findByGenreName(SOURCE))
                .thenReturn(List.of(BookFixture.bookOf(source)));

        consolidationService.consolidate(SAGA_ID, new GenreCommand(SOURCE, TARGET, null));

        return PublishedMessage.of(outboxRepository, "GenreConsolidated");
    }

    @PactVerifyProvider("a CommandRejected reply to ConsolidateGenre")
    public MessageAndMetadata consolidateGenreRejected() {
        when(genreRepository.findByString(SOURCE)).thenReturn(Optional.empty());
        when(genreRepository.findByString(TARGET)).thenReturn(Optional.of(target));

        consolidationService.consolidate(SAGA_ID, new GenreCommand(SOURCE, TARGET, null));

        return PublishedMessage.of(outboxRepository, "CommandRejected");
    }

    @PactVerifyProvider("a GenreMergeFinalized reply")
    public MessageAndMetadata genreMergeFinalized() {
        finalizeMerge();
        return PublishedMessage.of(outboxRepository, "GenreMergeFinalized");
    }

    @PactVerifyProvider("a GenreMerged event")
    public MessageAndMetadata genreMerged() {
        finalizeMerge();
        return PublishedMessage.of(outboxRepository, "GenreMerged");
    }

    @PactVerifyProvider("a GenreConsolidationReverted reply")
    public MessageAndMetadata genreConsolidationReverted() {
        givenTheGenres();
        source.mergeInto(target);
        Book moved = BookFixture.bookOf(target);
        when(bookRepository.findByIsbn(BookFixture.ISBN)).thenReturn(Optional.of(moved));

        consolidationService.revert(
                SAGA_ID, new GenreCommand(SOURCE, TARGET, List.of(BookFixture.ISBN)));

        return PublishedMessage.of(outboxRepository, "GenreConsolidationReverted");
    }

    private void finalizeMerge() {
        givenTheGenres();
        source.mergeInto(target);
        when(bookRepository.findByGenreName(SOURCE)).thenReturn(List.of());

        consolidationService.finalizeMerge(SAGA_ID, new GenreCommand(SOURCE, TARGET, null));
    }

    private void givenTheGenres() {
        when(genreRepository.findByString(SOURCE)).thenReturn(Optional.of(source));
        when(genreRepository.findByString(TARGET)).thenReturn(Optional.of(target));
    }
}
