package pt.psoft.g1.psoftg1.lendingmanagement.services;

import static pt.psoft.g1.psoftg1.lendingmanagement.services.LostLendingMessages.*;

import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.psoft.g1.psoftg1.lendingmanagement.model.Lending;
import pt.psoft.g1.psoftg1.lendingmanagement.model.LendingOutcome;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.LendingRepository;
import pt.psoft.g1.psoftg1.shared.messaging.Outbox;

@Service
@RequiredArgsConstructor
public class LostLendingServiceImpl implements LostLendingService {

    private final LendingRepository lendingRepository;

    private final Outbox outbox;

    @Override
    @Transactional
    public void closeAsLost(String sagaId, LostLendingCommand command) {
        Optional<Lending> lending = lendingRepository.findByLendingNumber(command.lendingNumber());
        if (lending.isPresent() && lending.get().isActive()) {
            close(sagaId, lending.get());
        } else {
            reject(
                    sagaId,
                    CLOSE_LENDING_AS_LOST,
                    "Lending " + command.lendingNumber() + " is not active");
        }
    }

    @Override
    @Transactional
    public void reopen(String sagaId, LostLendingCommand command) {
        Optional<Lending> lending = lendingRepository.findByLendingNumber(command.lendingNumber());
        if (lending.isPresent()) {
            reopenExisting(sagaId, lending.get());
        } else {
            reject(
                    sagaId,
                    REOPEN_LENDING,
                    "Lending " + command.lendingNumber() + " does not exist");
        }
    }

    private void close(String sagaId, Lending lending) {
        lending.closeAsLost();
        reply(sagaId, LENDING_CLOSED_AS_LOST, lendingRepository.save(lending));
    }

    private void reopenExisting(String sagaId, Lending lending) {
        if (lending.getOutcome() == LendingOutcome.LOST) {
            lending.reopen();
            reply(sagaId, LENDING_REOPENED, lendingRepository.save(lending));
        } else {
            reply(sagaId, LENDING_REOPENED, lending);
        }
    }

    private void reply(String sagaId, String type, Lending lending) {
        outbox.sendCommand(REPLIES_KEY, type, sagaId, LostLendingReply.of(lending));
    }

    private void reject(String sagaId, String command, String reason) {
        outbox.sendCommand(
                REPLIES_KEY, COMMAND_REJECTED, sagaId, new CommandRejection(command, reason));
    }
}
