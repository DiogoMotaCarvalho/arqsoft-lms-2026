package pt.psoft.g1.psoftg1.genremanagement.services;

import static pt.psoft.g1.psoftg1.genremanagement.services.GenreMessages.COMMAND_REJECTED;
import static pt.psoft.g1.psoftg1.genremanagement.services.GenreMessages.CONSOLIDATE_GENRE;
import static pt.psoft.g1.psoftg1.genremanagement.services.GenreMessages.FINALIZE_GENRE_MERGE;
import static pt.psoft.g1.psoftg1.genremanagement.services.GenreMessages.GENRE_CONSOLIDATED;
import static pt.psoft.g1.psoftg1.genremanagement.services.GenreMessages.GENRE_CONSOLIDATION_REVERTED;
import static pt.psoft.g1.psoftg1.genremanagement.services.GenreMessages.GENRE_MERGED;
import static pt.psoft.g1.psoftg1.genremanagement.services.GenreMessages.GENRE_MERGED_KEY;
import static pt.psoft.g1.psoftg1.genremanagement.services.GenreMessages.GENRE_MERGE_FINALIZED;
import static pt.psoft.g1.psoftg1.genremanagement.services.GenreMessages.REPLIES_KEY;
import static pt.psoft.g1.psoftg1.genremanagement.services.GenreMessages.REVERT_GENRE_CONSOLIDATION;

import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.psoft.g1.psoftg1.bookmanagement.model.Book;
import pt.psoft.g1.psoftg1.bookmanagement.repositories.BookRepository;
import pt.psoft.g1.psoftg1.bookmanagement.services.BookAnnouncer;
import pt.psoft.g1.psoftg1.genremanagement.model.Genre;
import pt.psoft.g1.psoftg1.genremanagement.repositories.GenreRepository;
import pt.psoft.g1.psoftg1.shared.messaging.Outbox;

@Service
@RequiredArgsConstructor
public class GenreConsolidationServiceImpl implements GenreConsolidationService {

    private final GenreRepository genreRepository;

    private final BookRepository bookRepository;

    private final Outbox outbox;

    private final BookAnnouncer bookAnnouncer;

    @Override
    @Transactional
    public void consolidate(String sagaId, GenreCommand command) {
        Optional<Genre> source = genreRepository.findByString(command.sourceGenreId());
        Optional<Genre> target = genreRepository.findByString(command.targetGenreId());
        if (source.isPresent() && target.isPresent()) {
            merge(sagaId, source.get(), target.get());
        } else {
            reject(sagaId, CONSOLIDATE_GENRE, unknownGenres(command));
        }
    }

    @Override
    @Transactional
    public void finalizeMerge(String sagaId, GenreCommand command) {
        Optional<Genre> source = genreRepository.findByString(command.sourceGenreId());
        Optional<Genre> target = genreRepository.findByString(command.targetGenreId());
        if (source.isPresent() && target.isPresent()) {
            finalizeExisting(sagaId, source.get(), target.get());
        } else {
            finalizeMissing(sagaId, command, target.isPresent());
        }
    }

    @Override
    @Transactional
    public void revert(String sagaId, GenreCommand command) {
        Optional<Genre> source = genreRepository.findByString(command.sourceGenreId());
        Optional<Genre> target = genreRepository.findByString(command.targetGenreId());
        if (source.isPresent() && target.isPresent()) {
            restore(sagaId, source.get(), target.get(), command.isbns());
        } else {
            reject(sagaId, REVERT_GENRE_CONSOLIDATION, unknownGenres(command));
        }
    }

    private void merge(String sagaId, Genre source, Genre target) {
        Optional<String> refusal = tryMerge(source, target);
        if (refusal.isEmpty()) {
            List<String> moved = moveBooks(source, target);
            reply(sagaId, GENRE_CONSOLIDATED, source, target, moved);
        } else {
            reject(sagaId, CONSOLIDATE_GENRE, refusal.get());
        }
    }

    private static Optional<String> tryMerge(Genre source, Genre target) {
        try {
            source.mergeInto(target);
            return Optional.empty();
        } catch (IllegalArgumentException | IllegalStateException e) {
            return Optional.of(e.getMessage());
        }
    }

    private List<String> moveBooks(Genre source, Genre target) {
        List<Book> books = bookRepository.findByGenreName(source.getGenre());
        books.forEach(book -> book.reclassify(target));
        bookAnnouncer.updated(books);
        return books.stream().map(Book::getIsbn).toList();
    }

    private void finalizeExisting(String sagaId, Genre source, Genre target) {
        if (target.getGenre().equals(source.getMergedInto())) {
            List<String> moved = moveBooks(source, target);
            genreRepository.delete(source);
            outbox.publishEvent(
                    GENRE_MERGED_KEY,
                    GENRE_MERGED,
                    new GenreMergedEvent(source.getGenre(), target.getGenre()));
            reply(sagaId, GENRE_MERGE_FINALIZED, source, target, moved);
        } else {
            reject(
                    sagaId,
                    FINALIZE_GENRE_MERGE,
                    "Genre " + source.getGenre() + " is not merged into " + target.getGenre());
        }
    }

    private void finalizeMissing(String sagaId, GenreCommand command, boolean targetExists) {
        if (targetExists) {
            outbox.sendCommand(
                    REPLIES_KEY,
                    GENRE_MERGE_FINALIZED,
                    sagaId,
                    new GenreReply(command.sourceGenreId(), command.targetGenreId(), List.of(), 0));
        } else {
            reject(sagaId, FINALIZE_GENRE_MERGE, unknownGenres(command));
        }
    }

    private void restore(String sagaId, Genre source, Genre target, List<String> isbns) {
        List<Book> books =
                isbns.stream()
                        .map(bookRepository::findByIsbn)
                        .flatMap(Optional::stream)
                        .filter(book -> book.getGenre().getGenre().equals(target.getGenre()))
                        .toList();
        books.forEach(book -> book.reclassify(source));
        bookAnnouncer.updated(books);
        source.restore();
        reply(
                sagaId,
                GENRE_CONSOLIDATION_REVERTED,
                source,
                target,
                books.stream().map(Book::getIsbn).toList());
    }

    private void reply(String sagaId, String type, Genre source, Genre target, List<String> isbns) {
        outbox.sendCommand(
                REPLIES_KEY,
                type,
                sagaId,
                new GenreReply(source.getGenre(), target.getGenre(), isbns, isbns.size()));
    }

    private void reject(String sagaId, String command, String reason) {
        outbox.sendCommand(
                REPLIES_KEY, COMMAND_REJECTED, sagaId, new CommandRejection(command, reason));
    }

    private static String unknownGenres(GenreCommand command) {
        return "Genre "
                + command.sourceGenreId()
                + " or "
                + command.targetGenreId()
                + " does not exist";
    }
}
