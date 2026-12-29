package pt.psoft.g1.psoftg1.readermanagement.services;

import java.util.List;
import java.util.Optional;
import pt.psoft.g1.psoftg1.readermanagement.model.ReaderDetails;
import pt.psoft.g1.psoftg1.shared.services.Page;

public interface ReaderService {

    ReaderDetails create(CreateReaderRequest request, String photoURI);

    ReaderDetails update(
            String userId, UpdateReaderRequest request, long desiredVersion, String photoURI);

    Optional<ReaderDetails> findByUserId(String userId);

    Optional<ReaderDetails> findByReaderNumber(String readerNumber);

    List<ReaderDetails> findByPhoneNumber(String phoneNumber);

    List<ReaderDetails> findByName(String name);

    Iterable<ReaderDetails> findAll();

    Optional<ReaderDetails> removeReaderPhoto(String readerNumber, long desiredVersion);

    List<ReaderDetails> searchReaders(Page page, SearchReadersQuery query);
}
