package pt.psoft.g1.psoftg1.readermanagement.services;

import static pt.psoft.g1.psoftg1.readermanagement.services.GenreInterestMessages.*;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.psoft.g1.psoftg1.readermanagement.model.ReaderDetails;
import pt.psoft.g1.psoftg1.readermanagement.repositories.ReaderRepository;
import pt.psoft.g1.psoftg1.shared.messaging.Outbox;

@Service
@RequiredArgsConstructor
public class GenreInterestServiceImpl implements GenreInterestService {

    private final ReaderRepository readerRepository;

    private final Outbox outbox;

    @Override
    @Transactional
    public void replaceGenre(String sagaId, GenreInterestCommand command) {
        if (command.isValid()) {
            replaceValidGenre(sagaId, command);
        } else {
            outbox.sendCommand(
                    REPLIES_KEY,
                    COMMAND_REJECTED,
                    sagaId,
                    new GenreInterestRejection(
                            REPLACE_GENRE_INTEREST, "Source and target genres must differ"));
        }
    }

    private void replaceValidGenre(String sagaId, GenreInterestCommand command) {
        List<ReaderDetails> readers =
                readerRepository.findByInterestGenreId(command.sourceGenreId());
        long updated =
                readers.stream()
                        .filter(
                                reader ->
                                        reader.replaceInterest(
                                                command.sourceGenreId(), command.targetGenreId()))
                        .count();
        outbox.sendCommand(
                REPLIES_KEY,
                GENRE_INTEREST_REPLACED,
                sagaId,
                new GenreInterestReply(
                        command.sourceGenreId(), command.targetGenreId(), (int) updated));
    }
}
