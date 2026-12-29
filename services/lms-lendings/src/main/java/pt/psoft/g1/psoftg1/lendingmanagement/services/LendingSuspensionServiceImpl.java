package pt.psoft.g1.psoftg1.lendingmanagement.services;

import static pt.psoft.g1.psoftg1.lendingmanagement.services.LendingSuspensionMessages.*;

import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.psoft.g1.psoftg1.lendingmanagement.model.Lending;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.ReaderReplica;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.LendingRepository;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.ReaderReplicaRepository;
import pt.psoft.g1.psoftg1.shared.messaging.Outbox;

@Service
@RequiredArgsConstructor
public class LendingSuspensionServiceImpl implements LendingSuspensionService {

    private final ReaderReplicaRepository readerReplicaRepository;

    private final LendingRepository lendingRepository;

    private final Outbox outbox;

    @Override
    @Transactional
    public void suspend(String sagaId, LendingSuspensionCommand command) {
        Optional<ReaderReplica> reader =
                readerReplicaRepository.findByReaderNumberForUpdate(command.readerNumber());
        if (reader.isPresent()) {
            suspendKnownReader(sagaId, reader.get());
        } else {
            rejectUnknown(sagaId, SUSPEND_LENDING, command.readerNumber());
        }
    }

    @Override
    @Transactional
    public void resume(String sagaId, LendingSuspensionCommand command) {
        Optional<ReaderReplica> reader =
                readerReplicaRepository.findByReaderNumberForUpdate(command.readerNumber());
        if (reader.isPresent()) {
            reader.get().resumeLending();
            readerReplicaRepository.save(reader.get());
            reply(sagaId, LENDING_RESUMED, command.readerNumber());
        } else {
            rejectUnknown(sagaId, RESUME_LENDING, command.readerNumber());
        }
    }

    private void suspendKnownReader(String sagaId, ReaderReplica reader) {
        if (reader.isLendingSuspended()) {
            reject(
                    sagaId,
                    SUSPEND_LENDING,
                    "Lending is already suspended for reader " + reader.getReaderNumber());
        } else {
            suspendActiveReader(sagaId, reader);
        }
    }

    private void suspendActiveReader(String sagaId, ReaderReplica reader) {
        List<String> activeLoans =
                lendingRepository.listOutstandingByReaderNumber(reader.getReaderNumber()).stream()
                        .map(Lending::getLendingNumber)
                        .toList();
        if (activeLoans.isEmpty()) {
            reader.suspendLending();
            readerReplicaRepository.save(reader);
            reply(sagaId, LENDING_SUSPENDED, reader.getReaderNumber());
        } else {
            outbox.sendCommand(
                    REPLIES_KEY,
                    LENDING_SUSPENSION_REJECTED,
                    sagaId,
                    new LendingSuspensionRejection(
                            SUSPEND_LENDING,
                            "Reader " + reader.getReaderNumber() + " has active loans",
                            reader.getReaderNumber(),
                            activeLoans));
        }
    }

    private void reply(String sagaId, String type, String readerNumber) {
        outbox.sendCommand(REPLIES_KEY, type, sagaId, new LendingSuspensionReply(readerNumber));
    }

    private void rejectUnknown(String sagaId, String command, String readerNumber) {
        reject(sagaId, command, "Reader " + readerNumber + " not found");
    }

    private void reject(String sagaId, String command, String reason) {
        outbox.sendCommand(
                REPLIES_KEY,
                COMMAND_REJECTED,
                sagaId,
                new LendingCommandRejection(command, reason));
    }
}
