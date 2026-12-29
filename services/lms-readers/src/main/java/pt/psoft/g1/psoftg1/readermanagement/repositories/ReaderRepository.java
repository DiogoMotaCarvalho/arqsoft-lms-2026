package pt.psoft.g1.psoftg1.readermanagement.repositories;

import java.util.List;
import java.util.Optional;
import pt.psoft.g1.psoftg1.readermanagement.model.ReaderDetails;
import pt.psoft.g1.psoftg1.readermanagement.services.SearchReadersQuery;
import pt.psoft.g1.psoftg1.shared.services.Page;

public interface ReaderRepository {

    Optional<ReaderDetails> findByReaderNumber(String readerNumber);

    List<ReaderDetails> findByPhoneNumber(String phoneNumber);

    Optional<ReaderDetails> findByUserId(String userId);

    List<ReaderDetails> findByFullNameLike(String name);

    List<ReaderDetails> findByInterestGenreId(String genreId);

    int nextReaderSequence();

    ReaderDetails save(ReaderDetails readerDetails);

    ReaderDetails saveAndFlush(ReaderDetails readerDetails);

    Iterable<ReaderDetails> findAll();

    List<ReaderDetails> searchReaderDetails(Page page, SearchReadersQuery query);
}
