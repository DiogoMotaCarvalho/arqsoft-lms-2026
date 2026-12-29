package pt.psoft.g1.psoftg1.readermanagement.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pt.psoft.g1.psoftg1.readermanagement.model.ReaderDetails;
import pt.psoft.g1.psoftg1.readermanagement.model.ReaderNumber;
import pt.psoft.g1.psoftg1.readermanagement.repositories.ReaderRepository;
import pt.psoft.g1.psoftg1.shared.messaging.Outbox;

@ExtendWith(MockitoExtension.class)
class GenreInterestServiceImplTest {

    @Mock private ReaderRepository readerRepository;

    @Mock private Outbox outbox;

    @InjectMocks private GenreInterestServiceImpl service;

    @Test
    void ensureEveryInterestedReaderMovesToTheTargetGenreAndTheCountIsReplied() {
        ReaderDetails ana = reader(1, List.of("Romance", "Fantasia"));
        ReaderDetails rui = reader(2, List.of("Thriller", "Romance"));
        when(readerRepository.findByInterestGenreId("Romance")).thenReturn(List.of(ana, rui));

        service.replaceGenre("saga-1", new GenreInterestCommand("Romance", "Thriller"));

        assertThat(ana.getInterestGenreIds()).containsExactly("Thriller", "Fantasia");
        assertThat(rui.getInterestGenreIds()).containsExactly("Thriller");
        verify(outbox)
                .sendCommand(
                        "process.replies",
                        "GenreInterestReplaced",
                        "saga-1",
                        new GenreInterestReply("Romance", "Thriller", 2));
    }

    @Test
    void ensureNoInterestedReaderRepliesZero() {
        when(readerRepository.findByInterestGenreId("Romance")).thenReturn(List.of());

        service.replaceGenre("saga-1", new GenreInterestCommand("Romance", "Thriller"));

        verify(outbox)
                .sendCommand(
                        "process.replies",
                        "GenreInterestReplaced",
                        "saga-1",
                        new GenreInterestReply("Romance", "Thriller", 0));
    }

    @Test
    void ensureCommandWithoutTargetIsRejected() {
        service.replaceGenre("saga-1", new GenreInterestCommand("Romance", null));

        verify(outbox)
                .sendCommand(
                        "process.replies",
                        "CommandRejected",
                        "saga-1",
                        new GenreInterestRejection(
                                "ReplaceGenreInterest", "Source and target genres must differ"));
    }

    @Test
    void ensureCommandWithTheSameGenreIsRejected() {
        service.replaceGenre("saga-1", new GenreInterestCommand("Romance", "Romance"));

        verify(outbox)
                .sendCommand(
                        "process.replies",
                        "CommandRejected",
                        "saga-1",
                        new GenreInterestRejection(
                                "ReplaceGenreInterest", "Source and target genres must differ"));
    }

    private static ReaderDetails reader(int sequence, List<String> interests) {
        return new ReaderDetails(
                new ReaderNumber(2025, sequence),
                "reader" + sequence + "@example.org",
                "Reader Name",
                "2000-01-01",
                "919191919",
                true,
                false,
                false,
                null,
                interests);
    }
}
