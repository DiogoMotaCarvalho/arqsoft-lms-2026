package pt.psoft.g1.psoftg1.readermanagement.services;

import static pt.psoft.g1.psoftg1.readermanagement.services.MembershipMessages.*;

import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.psoft.g1.psoftg1.readermanagement.model.MembershipStatus;
import pt.psoft.g1.psoftg1.readermanagement.model.ReaderDetails;
import pt.psoft.g1.psoftg1.readermanagement.repositories.ReaderRepository;
import pt.psoft.g1.psoftg1.shared.messaging.Outbox;

@Service
@RequiredArgsConstructor
public class MembershipServiceImpl implements MembershipService {

    private final ReaderRepository readerRepository;

    private final Outbox outbox;

    @Override
    @Transactional
    public void close(String sagaId, MembershipCommand command) {
        Optional<ReaderDetails> reader =
                readerRepository.findByReaderNumber(command.readerNumber());
        if (reader.isPresent()) {
            closeKnownReader(sagaId, reader.get());
        } else {
            rejectUnknown(sagaId, CLOSE_MEMBERSHIP, command.readerNumber());
        }
    }

    @Override
    @Transactional
    public void reopen(String sagaId, MembershipCommand command) {
        Optional<ReaderDetails> reader =
                readerRepository.findByReaderNumber(command.readerNumber());
        if (reader.isPresent()) {
            reopenKnownReader(sagaId, reader.get());
        } else {
            rejectUnknown(sagaId, REOPEN_MEMBERSHIP, command.readerNumber());
        }
    }

    private void closeKnownReader(String sagaId, ReaderDetails reader) {
        if (reader.getMembershipStatus() == MembershipStatus.ACTIVE) {
            reader.closeMembership();
            reply(sagaId, MEMBERSHIP_CLOSED, announce(reader));
        } else {
            reject(
                    sagaId,
                    CLOSE_MEMBERSHIP,
                    "Membership of reader "
                            + reader.getReaderNumber()
                            + " is "
                            + reader.getMembershipStatus());
        }
    }

    private void reopenKnownReader(String sagaId, ReaderDetails reader) {
        if (reader.getMembershipStatus() == MembershipStatus.CLOSED) {
            reader.reopenMembership();
            reply(sagaId, MEMBERSHIP_REOPENED, announce(reader));
        } else {
            reply(sagaId, MEMBERSHIP_REOPENED, reader);
        }
    }

    private ReaderDetails announce(ReaderDetails reader) {
        ReaderDetails saved = readerRepository.saveAndFlush(reader);
        outbox.publishEvent(STATUS_CHANGED_KEY, READER_STATUS_CHANGED, ReaderPayload.of(saved));
        return saved;
    }

    private void reply(String sagaId, String type, ReaderDetails reader) {
        outbox.sendCommand(
                REPLIES_KEY,
                type,
                sagaId,
                new MembershipReply(
                        reader.getReaderNumber(),
                        reader.getUserId(),
                        reader.getMembershipStatus().name()));
    }

    private void rejectUnknown(String sagaId, String command, String readerNumber) {
        reject(sagaId, command, "Reader " + readerNumber + " not found");
    }

    private void reject(String sagaId, String command, String reason) {
        outbox.sendCommand(
                REPLIES_KEY, COMMAND_REJECTED, sagaId, new MembershipRejection(command, reason));
    }
}
