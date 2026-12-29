package pt.psoft.g1.psoftg1.readermanagement.services;

import static pt.psoft.g1.psoftg1.readermanagement.services.ReaderBlockMessages.BLOCK_READER;
import static pt.psoft.g1.psoftg1.readermanagement.services.ReaderBlockMessages.COMMAND_REJECTED;
import static pt.psoft.g1.psoftg1.readermanagement.services.ReaderBlockMessages.READER_BLOCKED;
import static pt.psoft.g1.psoftg1.readermanagement.services.ReaderBlockMessages.READER_STATUS_CHANGED;
import static pt.psoft.g1.psoftg1.readermanagement.services.ReaderBlockMessages.READER_STATUS_CHANGED_KEY;
import static pt.psoft.g1.psoftg1.readermanagement.services.ReaderBlockMessages.REPLIES_KEY;

import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.psoft.g1.psoftg1.readermanagement.model.ReaderDetails;
import pt.psoft.g1.psoftg1.readermanagement.repositories.ReaderRepository;
import pt.psoft.g1.psoftg1.shared.messaging.Outbox;

@Service
@RequiredArgsConstructor
public class ReaderBlockServiceImpl implements ReaderBlockService {

    private final ReaderRepository readerRepository;

    private final Outbox outbox;

    @Override
    @Transactional
    public void block(String sagaId, ReaderBlockCommand command) {
        Optional<ReaderDetails> reader =
                readerRepository.findByReaderNumber(command.readerNumber());
        if (reader.isPresent()) {
            blockExisting(sagaId, reader.get(), command);
        } else {
            reject(sagaId, "Reader " + command.readerNumber() + " does not exist");
        }
    }

    private void blockExisting(String sagaId, ReaderDetails reader, ReaderBlockCommand command) {
        switch (reader.getMembershipStatus()) {
            case ACTIVE -> {
                reader.block();
                ReaderDetails saved = readerRepository.saveAndFlush(reader);
                outbox.publishEvent(
                        READER_STATUS_CHANGED_KEY, READER_STATUS_CHANGED, ReaderPayload.of(saved));
                reply(sagaId, command);
            }
            case BLOCKED -> reply(sagaId, command);
            default ->
                    reject(
                            sagaId,
                            "Membership of reader "
                                    + command.readerNumber()
                                    + " is "
                                    + reader.getMembershipStatus());
        }
    }

    private void reply(String sagaId, ReaderBlockCommand command) {
        outbox.sendCommand(REPLIES_KEY, READER_BLOCKED, sagaId, command);
    }

    private void reject(String sagaId, String reason) {
        outbox.sendCommand(
                REPLIES_KEY,
                COMMAND_REJECTED,
                sagaId,
                new ReaderBlockRejection(BLOCK_READER, reason));
    }
}
