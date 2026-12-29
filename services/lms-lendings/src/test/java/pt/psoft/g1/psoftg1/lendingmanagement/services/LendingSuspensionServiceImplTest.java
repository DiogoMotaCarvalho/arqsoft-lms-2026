package pt.psoft.g1.psoftg1.lendingmanagement.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pt.psoft.g1.psoftg1.lendingmanagement.model.Lending;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.MembershipStatus;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.ReaderReplica;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.LendingRepository;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.ReaderReplicaRepository;
import pt.psoft.g1.psoftg1.shared.messaging.Outbox;

@ExtendWith(MockitoExtension.class)
class LendingSuspensionServiceImplTest {

    private static final String SAGA_ID = "saga-1";

    private static final String READER_NUMBER = "2026/1";

    @Mock private ReaderReplicaRepository readerReplicaRepository;

    @Mock private LendingRepository lendingRepository;

    @Mock private Outbox outbox;

    @InjectMocks private LendingSuspensionServiceImpl service;

    @Test
    void ensureReaderWithoutActiveLoansIsSuspended() {
        ReaderReplica reader = knownReader();
        when(lendingRepository.listOutstandingByReaderNumber(READER_NUMBER)).thenReturn(List.of());

        service.suspend(SAGA_ID, new LendingSuspensionCommand(READER_NUMBER));

        assertThat(reader.isLendingSuspended()).isTrue();
        verify(outbox)
                .sendCommand(
                        LendingSuspensionMessages.REPLIES_KEY,
                        LendingSuspensionMessages.LENDING_SUSPENDED,
                        SAGA_ID,
                        new LendingSuspensionReply(READER_NUMBER));
    }

    @Test
    void ensureReaderWithActiveLoansIsRejectedWithTheLoans() {
        ReaderReplica reader = knownReader();
        Lending lending = mock(Lending.class);
        when(lending.getLendingNumber()).thenReturn("2026/10");
        when(lendingRepository.listOutstandingByReaderNumber(READER_NUMBER))
                .thenReturn(List.of(lending));

        service.suspend(SAGA_ID, new LendingSuspensionCommand(READER_NUMBER));

        assertThat(reader.isLendingSuspended()).isFalse();
        verify(outbox)
                .sendCommand(
                        LendingSuspensionMessages.REPLIES_KEY,
                        LendingSuspensionMessages.LENDING_SUSPENSION_REJECTED,
                        SAGA_ID,
                        new LendingSuspensionRejection(
                                LendingSuspensionMessages.SUSPEND_LENDING,
                                "Reader 2026/1 has active loans",
                                READER_NUMBER,
                                List.of("2026/10")));
    }

    @Test
    void ensureAlreadySuspendedReaderIsRejected() {
        knownReader().suspendLending();

        service.suspend(SAGA_ID, new LendingSuspensionCommand(READER_NUMBER));

        verify(outbox)
                .sendCommand(
                        LendingSuspensionMessages.REPLIES_KEY,
                        LendingSuspensionMessages.COMMAND_REJECTED,
                        SAGA_ID,
                        new LendingCommandRejection(
                                LendingSuspensionMessages.SUSPEND_LENDING,
                                "Lending is already suspended for reader 2026/1"));
    }

    @Test
    void ensureUnknownReaderIsRejected() {
        when(readerReplicaRepository.findByReaderNumberForUpdate(READER_NUMBER))
                .thenReturn(Optional.empty());

        service.suspend(SAGA_ID, new LendingSuspensionCommand(READER_NUMBER));

        verify(outbox)
                .sendCommand(
                        LendingSuspensionMessages.REPLIES_KEY,
                        LendingSuspensionMessages.COMMAND_REJECTED,
                        SAGA_ID,
                        new LendingCommandRejection(
                                LendingSuspensionMessages.SUSPEND_LENDING,
                                "Reader 2026/1 not found"));
    }

    @Test
    void ensureSuspendedReaderIsResumed() {
        ReaderReplica reader = knownReader();
        reader.suspendLending();

        service.resume(SAGA_ID, new LendingSuspensionCommand(READER_NUMBER));

        assertThat(reader.isLendingSuspended()).isFalse();
        verify(outbox)
                .sendCommand(
                        LendingSuspensionMessages.REPLIES_KEY,
                        LendingSuspensionMessages.LENDING_RESUMED,
                        SAGA_ID,
                        new LendingSuspensionReply(READER_NUMBER));
    }

    @Test
    void ensureResumeOfAnUnknownReaderIsRejected() {
        when(readerReplicaRepository.findByReaderNumberForUpdate(READER_NUMBER))
                .thenReturn(Optional.empty());

        service.resume(SAGA_ID, new LendingSuspensionCommand(READER_NUMBER));

        verify(outbox)
                .sendCommand(
                        LendingSuspensionMessages.REPLIES_KEY,
                        LendingSuspensionMessages.COMMAND_REJECTED,
                        SAGA_ID,
                        new LendingCommandRejection(
                                LendingSuspensionMessages.RESUME_LENDING,
                                "Reader 2026/1 not found"));
    }

    private ReaderReplica knownReader() {
        ReaderReplica reader =
                new ReaderReplica(
                        READER_NUMBER, "manuel@gmail.com", "919191919", MembershipStatus.ACTIVE);
        when(readerReplicaRepository.findByReaderNumberForUpdate(READER_NUMBER))
                .thenReturn(Optional.of(reader));
        return reader;
    }
}
