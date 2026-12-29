package pt.psoft.g1.psoftg1.genremanagement.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static pt.psoft.g1.psoftg1.genremanagement.services.GenreMessages.*;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pt.psoft.g1.psoftg1.authormanagement.model.Author;
import pt.psoft.g1.psoftg1.bookmanagement.model.Book;
import pt.psoft.g1.psoftg1.bookmanagement.repositories.BookRepository;
import pt.psoft.g1.psoftg1.bookmanagement.services.BookAnnouncer;
import pt.psoft.g1.psoftg1.genremanagement.model.Genre;
import pt.psoft.g1.psoftg1.genremanagement.repositories.GenreRepository;
import pt.psoft.g1.psoftg1.shared.messaging.Outbox;

@ExtendWith(MockitoExtension.class)
class GenreConsolidationServiceImplTest {

    private static final String SAGA = "saga-1";

    private static final String ISBN_1 = "9782826012092";

    private static final String ISBN_2 = "9789720706386";

    @Mock private GenreRepository genreRepository;

    @Mock private BookRepository bookRepository;

    @Mock private Outbox outbox;

    @Mock private BookAnnouncer bookAnnouncer;

    @InjectMocks private GenreConsolidationServiceImpl service;

    private Genre romance;

    private Genre thriller;

    private Book first;

    private Book second;

    @BeforeEach
    void setUp() {
        romance = new Genre("Romance");
        thriller = new Genre("Thriller");
        first = book(ISBN_1, romance);
        second = book(ISBN_2, romance);
    }

    @Test
    void ensureConsolidationMarksTheSourceMergedAndMovesEveryBook() {
        knownGenres();
        when(bookRepository.findByGenreName("Romance")).thenReturn(List.of(first, second));

        service.consolidate(SAGA, command(List.of()));

        assertThat(romance.getMergedInto()).isEqualTo("Thriller");
        assertThat(first.getGenre()).isEqualTo(thriller);
        assertThat(second.getGenre()).isEqualTo(thriller);
        verify(bookAnnouncer).updated(List.of(first, second));
        verify(outbox)
                .sendCommand(
                        REPLIES_KEY,
                        GENRE_CONSOLIDATED,
                        SAGA,
                        new GenreReply("Romance", "Thriller", List.of(ISBN_1, ISBN_2), 2));
    }

    @Test
    void ensureConsolidationOfUnknownGenreIsRejected() {
        when(genreRepository.findByString("Romance")).thenReturn(Optional.of(romance));
        when(genreRepository.findByString("Thriller")).thenReturn(Optional.empty());

        service.consolidate(SAGA, command(List.of()));

        verifyRejected(CONSOLIDATE_GENRE, "Genre Romance or Thriller does not exist");
        assertThat(romance.isMerged()).isFalse();
    }

    @Test
    void ensureConsolidationIntoMergedTargetIsRejected() {
        thriller.mergeInto(new Genre("Fantasia"));
        knownGenres();

        service.consolidate(SAGA, command(List.of()));

        verifyRejected(CONSOLIDATE_GENRE, "Merged genres cannot take part in a merge");
        verify(bookRepository, never()).findByGenreName(anyString());
    }

    @Test
    void ensureConsolidationIntoItselfIsRejected() {
        when(genreRepository.findByString("Romance")).thenReturn(Optional.of(romance));

        service.consolidate(SAGA, new GenreCommand("Romance", "Romance", List.of()));

        verifyRejected(CONSOLIDATE_GENRE, "A genre cannot be merged into itself");
    }

    @Test
    void ensureFinalizationMovesLateBooksDeletesTheSourceAndAnnouncesTheMerge() {
        romance.mergeInto(thriller);
        knownGenres();
        when(bookRepository.findByGenreName("Romance")).thenReturn(List.of(first));

        service.finalizeMerge(SAGA, command(List.of()));

        assertThat(first.getGenre()).isEqualTo(thriller);
        verify(genreRepository).delete(romance);
        verify(outbox)
                .publishEvent(
                        GENRE_MERGED_KEY,
                        GENRE_MERGED,
                        new GenreMergedEvent("Romance", "Thriller"));
        verify(outbox)
                .sendCommand(
                        REPLIES_KEY,
                        GENRE_MERGE_FINALIZED,
                        SAGA,
                        new GenreReply("Romance", "Thriller", List.of(ISBN_1), 1));
    }

    @Test
    void ensureFinalizationOfGenreThatIsNotMergedIsRejected() {
        knownGenres();

        service.finalizeMerge(SAGA, command(List.of()));

        verifyRejected(FINALIZE_GENRE_MERGE, "Genre Romance is not merged into Thriller");
        verify(genreRepository, never()).delete(any());
    }

    @Test
    void ensureFinalizationOfDeletedGenreRepliesWithoutChanges() {
        when(genreRepository.findByString("Romance")).thenReturn(Optional.empty());
        when(genreRepository.findByString("Thriller")).thenReturn(Optional.of(thriller));

        service.finalizeMerge(SAGA, command(List.of()));

        verify(genreRepository, never()).delete(any());
        verify(outbox)
                .sendCommand(
                        REPLIES_KEY,
                        GENRE_MERGE_FINALIZED,
                        SAGA,
                        new GenreReply("Romance", "Thriller", List.of(), 0));
    }

    @Test
    void ensureRevertRestoresTheMovedBooksAndTheSource() {
        romance.mergeInto(thriller);
        first.reclassify(thriller);
        second.reclassify(thriller);
        knownGenres();
        when(bookRepository.findByIsbn(ISBN_1)).thenReturn(Optional.of(first));
        when(bookRepository.findByIsbn(ISBN_2)).thenReturn(Optional.of(second));

        service.revert(SAGA, command(List.of(ISBN_1, ISBN_2)));

        assertThat(romance.isMerged()).isFalse();
        assertThat(first.getGenre()).isEqualTo(romance);
        assertThat(second.getGenre()).isEqualTo(romance);
        verify(bookAnnouncer).updated(List.of(first, second));
        verify(outbox)
                .sendCommand(
                        REPLIES_KEY,
                        GENRE_CONSOLIDATION_REVERTED,
                        SAGA,
                        new GenreReply("Romance", "Thriller", List.of(ISBN_1, ISBN_2), 2));
    }

    @Test
    void ensureRevertLeavesBooksReclassifiedSinceTheConsolidation() {
        romance.mergeInto(thriller);
        first.reclassify(new Genre("Fantasia"));
        knownGenres();
        when(bookRepository.findByIsbn(ISBN_1)).thenReturn(Optional.of(first));

        service.revert(SAGA, command(List.of(ISBN_1)));

        assertThat(first.getGenre().getGenre()).isEqualTo("Fantasia");
        verify(outbox)
                .sendCommand(
                        REPLIES_KEY,
                        GENRE_CONSOLIDATION_REVERTED,
                        SAGA,
                        new GenreReply("Romance", "Thriller", List.of(), 0));
    }

    @Test
    void ensureRevertOfDeletedGenreIsRejected() {
        when(genreRepository.findByString("Romance")).thenReturn(Optional.empty());
        when(genreRepository.findByString("Thriller")).thenReturn(Optional.of(thriller));

        service.revert(SAGA, command(List.of(ISBN_1)));

        verifyRejected(REVERT_GENRE_CONSOLIDATION, "Genre Romance or Thriller does not exist");
    }

    private void knownGenres() {
        when(genreRepository.findByString("Romance")).thenReturn(Optional.of(romance));
        when(genreRepository.findByString("Thriller")).thenReturn(Optional.of(thriller));
    }

    private void verifyRejected(String command, String reason) {
        verify(outbox)
                .sendCommand(
                        REPLIES_KEY,
                        COMMAND_REJECTED,
                        SAGA,
                        new CommandRejection(command, reason));
        verify(outbox, never()).sendCommand(eq(REPLIES_KEY), eq(GENRE_CONSOLIDATED), any(), any());
    }

    private static GenreCommand command(List<String> isbns) {
        return new GenreCommand("Romance", "Thriller", isbns);
    }

    private static Book book(String isbn, Genre genre) {
        return new Book(
                isbn, "Title " + isbn, null, genre, List.of(new Author("Ana", "Bio", null)), null);
    }
}
