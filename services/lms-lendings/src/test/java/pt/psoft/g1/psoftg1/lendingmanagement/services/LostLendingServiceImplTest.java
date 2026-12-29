package pt.psoft.g1.psoftg1.lendingmanagement.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pt.psoft.g1.psoftg1.lendingmanagement.model.Lending;
import pt.psoft.g1.psoftg1.lendingmanagement.model.LendingOutcome;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.CopyReplica;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.CopyStatus;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.MembershipStatus;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.ReaderReplica;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.LendingRepository;
import pt.psoft.g1.psoftg1.shared.messaging.Outbox;

@ExtendWith(MockitoExtension.class)
class LostLendingServiceImplTest {

    private static final String SAGA = "saga-1";

    private static final LostLendingCommand COMMAND = new LostLendingCommand("2025/7");

    @Mock private LendingRepository lendingRepository;

    @Mock private Outbox outbox;

    @InjectMocks private LostLendingServiceImpl service;

    private final Lending lending =
            Lending.newBootstrappingLending(
                    new CopyReplica(
                            "9782826012092-1", "9782826012092", "O Inspetor Max", CopyStatus.LENT),
                    new ReaderReplica("2025/3", "manuel", "919191919", MembershipStatus.ACTIVE),
                    2025,
                    7,
                    LocalDate.now().minusDays(3),
                    null,
                    15,
                    50);

    @Test
    void ensureActiveLendingIsClosedAsLostAndRepliesItsCopyAndReader() {
        when(lendingRepository.findByLendingNumber("2025/7")).thenReturn(Optional.of(lending));
        when(lendingRepository.save(lending)).thenReturn(lending);

        service.closeAsLost(SAGA, COMMAND);

        assertThat(lending.getOutcome()).isEqualTo(LendingOutcome.LOST);
        verify(outbox)
                .sendCommand(
                        "process.replies",
                        "LendingClosedAsLost",
                        SAGA,
                        new LostLendingReply(
                                "2025/7", "9782826012092-1", "9782826012092", "2025/3"));
    }

    @Test
    void ensureReturnedLendingIsRejected() {
        lending.setReturned(0, null);
        when(lendingRepository.findByLendingNumber("2025/7")).thenReturn(Optional.of(lending));

        service.closeAsLost(SAGA, COMMAND);

        verify(outbox)
                .sendCommand(
                        "process.replies",
                        "CommandRejected",
                        SAGA,
                        new CommandRejection("CloseLendingAsLost", "Lending 2025/7 is not active"));
        verify(lendingRepository, never()).save(any());
    }

    @Test
    void ensureUnknownLendingIsRejected() {
        when(lendingRepository.findByLendingNumber("2025/7")).thenReturn(Optional.empty());

        service.closeAsLost(SAGA, COMMAND);

        verify(outbox)
                .sendCommand(
                        "process.replies",
                        "CommandRejected",
                        SAGA,
                        new CommandRejection("CloseLendingAsLost", "Lending 2025/7 is not active"));
    }

    @Test
    void ensureLostLendingIsReopened() {
        lending.closeAsLost();
        when(lendingRepository.findByLendingNumber("2025/7")).thenReturn(Optional.of(lending));
        when(lendingRepository.save(lending)).thenReturn(lending);

        service.reopen(SAGA, COMMAND);

        assertThat(lending.isActive()).isTrue();
        verify(outbox)
                .sendCommand(
                        "process.replies", "LendingReopened", SAGA, LostLendingReply.of(lending));
    }

    @Test
    void ensureReopeningAnActiveLendingRepliesWithoutChange() {
        when(lendingRepository.findByLendingNumber("2025/7")).thenReturn(Optional.of(lending));

        service.reopen(SAGA, COMMAND);

        verify(lendingRepository, never()).save(any());
        verify(outbox)
                .sendCommand(
                        "process.replies", "LendingReopened", SAGA, LostLendingReply.of(lending));
    }

    @Test
    void ensureReopeningAnUnknownLendingIsRejected() {
        when(lendingRepository.findByLendingNumber("2025/7")).thenReturn(Optional.empty());

        service.reopen(SAGA, COMMAND);

        verify(outbox)
                .sendCommand(
                        "process.replies",
                        "CommandRejected",
                        SAGA,
                        new CommandRejection("ReopenLending", "Lending 2025/7 does not exist"));
    }
}
