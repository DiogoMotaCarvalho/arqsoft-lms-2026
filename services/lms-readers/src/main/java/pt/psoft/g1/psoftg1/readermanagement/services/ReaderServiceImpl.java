package pt.psoft.g1.psoftg1.readermanagement.services;

import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.psoft.g1.psoftg1.exceptions.ConflictException;
import pt.psoft.g1.psoftg1.exceptions.NotFoundException;
import pt.psoft.g1.psoftg1.readermanagement.model.ReaderDetails;
import pt.psoft.g1.psoftg1.readermanagement.model.ReaderNumber;
import pt.psoft.g1.psoftg1.readermanagement.repositories.ReaderRepository;
import pt.psoft.g1.psoftg1.shared.messaging.MessageEnvelope;
import pt.psoft.g1.psoftg1.shared.messaging.Outbox;
import pt.psoft.g1.psoftg1.shared.repositories.ForbiddenNameRepository;
import pt.psoft.g1.psoftg1.shared.repositories.PhotoRepository;
import pt.psoft.g1.psoftg1.shared.services.Page;

@Service
@RequiredArgsConstructor
public class ReaderServiceImpl implements ReaderService {

    private final ReaderRepository readerRepo;

    private final ForbiddenNameRepository forbiddenNameRepository;

    private final PhotoRepository photoRepository;

    private final Outbox outbox;

    @Override
    @Transactional
    public ReaderDetails create(CreateReaderRequest request, String photoURI) {
        boolean newAccount = readerRepo.findByUserId(request.getUsername()).isEmpty();
        if (newAccount && !containsForbiddenWord(request.getFullName())) {
            ReaderDetails readerDetails =
                    new ReaderDetails(
                            new ReaderNumber(readerRepo.nextReaderSequence()),
                            request.getUsername(),
                            request.getFullName(),
                            request.getBirthDate(),
                            request.getPhoneNumber(),
                            request.getGdpr(),
                            request.getMarketing(),
                            request.getThirdParty(),
                            consistentPhoto(request.getPhoto() != null, photoURI),
                            request.getInterestList());
            ReaderDetails saved = readerRepo.saveAndFlush(readerDetails);
            announceRegistration(saved, request);
            return saved;
        } else {
            throw registrationRejection(newAccount);
        }
    }

    @Override
    @Transactional
    public ReaderDetails update(
            final String userId,
            final UpdateReaderRequest request,
            final long desiredVersion,
            final String photoURI) {
        final ReaderDetails readerDetails =
                readerRepo
                        .findByUserId(userId)
                        .orElseThrow(() -> new NotFoundException("Cannot find reader"));
        readerDetails.applyPatch(
                desiredVersion,
                request.getFullName(),
                request.getBirthDate(),
                request.getPhoneNumber(),
                request.getMarketing(),
                request.getThirdParty(),
                consistentPhoto(request.getPhoto() != null, photoURI),
                request.getInterestList());
        ReaderDetails saved = readerRepo.saveAndFlush(readerDetails);
        outbox.publishEvent("readers.reader.updated", "ReaderUpdated", ReaderPayload.of(saved));
        return saved;
    }

    private void announceRegistration(ReaderDetails reader, CreateReaderRequest request) {
        MessageEnvelope registered =
                outbox.publishEvent(
                        "readers.reader.registered", "ReaderRegistered", ReaderPayload.of(reader));
        outbox.sendCommand(
                "users.account.create",
                "CreateReaderAccount",
                registered.messageId(),
                new AccountPayload(
                        request.getUsername(), request.getPassword(), request.getFullName()));
    }

    @Override
    public Optional<ReaderDetails> findByReaderNumber(String readerNumber) {
        return readerRepo.findByReaderNumber(readerNumber);
    }

    @Override
    public List<ReaderDetails> findByPhoneNumber(String phoneNumber) {
        return readerRepo.findByPhoneNumber(phoneNumber);
    }

    @Override
    public List<ReaderDetails> findByName(String name) {
        return readerRepo.findByFullNameLike(name);
    }

    @Override
    public Optional<ReaderDetails> findByUserId(final String userId) {
        return readerRepo.findByUserId(userId);
    }

    @Override
    public Iterable<ReaderDetails> findAll() {
        return readerRepo.findAll();
    }

    @Override
    @Transactional
    public Optional<ReaderDetails> removeReaderPhoto(String readerNumber, long desiredVersion) {
        ReaderDetails readerDetails =
                readerRepo
                        .findByReaderNumber(readerNumber)
                        .orElseThrow(() -> new NotFoundException("Cannot find reader"));
        String photoFile = readerDetails.getPhoto().getPhotoFile();
        readerDetails.removePhoto(desiredVersion);
        Optional<ReaderDetails> updatedReader = Optional.of(readerRepo.save(readerDetails));
        photoRepository.deleteByPhotoFile(photoFile);
        return updatedReader;
    }

    @Override
    public List<ReaderDetails> searchReaders(Page page, SearchReadersQuery query) {
        Page effectivePage = Optional.ofNullable(page).orElse(new Page(1, 10));
        SearchReadersQuery effectiveQuery =
                Optional.ofNullable(query).orElse(new SearchReadersQuery("", "", ""));
        List<ReaderDetails> list = readerRepo.searchReaderDetails(effectivePage, effectiveQuery);
        if (list.isEmpty()) {
            throw new NotFoundException("No results match the search query");
        } else {
            return list;
        }
    }

    private boolean containsForbiddenWord(String fullName) {
        return List.of(fullName.split("\\s+")).stream()
                .anyMatch(
                        word ->
                                !forbiddenNameRepository
                                        .findByForbiddenNameIsContained(word)
                                        .isEmpty());
    }

    private static RuntimeException registrationRejection(boolean newAccount) {
        if (newAccount) {
            return new IllegalArgumentException("Name contains a forbidden word");
        } else {
            return new ConflictException("Username already exists!");
        }
    }

    private static String consistentPhoto(boolean fileProvided, String photoURI) {
        if (fileProvided) {
            return photoURI;
        } else {
            return null;
        }
    }
}
