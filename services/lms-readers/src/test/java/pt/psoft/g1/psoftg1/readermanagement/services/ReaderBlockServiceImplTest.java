package pt.psoft.g1.psoftg1.readermanagement.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pt.psoft.g1.psoftg1.readermanagement.model.MembershipStatus;
import pt.psoft.g1.psoftg1.readermanagement.model.ReaderDetails;
import pt.psoft.g1.psoftg1.readermanagement.model.ReaderNumber;
import pt.psoft.g1.psoftg1.readermanagement.repositories.ReaderRepository;
import pt.psoft.g1.psoftg1.shared.messaging.Outbox;

@ExtendWith(MockitoExtension.class)
class ReaderBlockServiceImplTest {

    private static final ReaderBlockCommand COMMAND = new ReaderBlockCommand("2025/1");

    @Mock private ReaderRepository readerRepository;

    @Mock private Outbox outbox;

    @InjectMocks private ReaderBlockServiceImpl service;

    @Test
    void ensureActiveReaderIsBlockedAnnouncedAndConfirmed() {
        ReaderDetails reader = reader();
        when(readerRepository.findByReaderNumber("2025/1")).thenReturn(Optional.of(reader));
        when(readerRepository.saveAndFlush(reader)).thenReturn(reader);

        service.block("saga-1", COMMAND);

        assertThat(reader.getMembershipStatus()).isEqualTo(MembershipStatus.BLOCKED);
        verify(outbox)
                .publishEvent(
                        "readers.reader.status-changed",
                        "ReaderStatusChanged",
                        ReaderPayload.of(reader));
        verify(outbox).sendCommand("process.replies", "ReaderBlocked", "saga-1", COMMAND);
    }

    @Test
    void ensureBlockedReaderIsConfirmedWithoutChange() {
        ReaderDetails reader = reader();
        reader.block();
        when(readerRepository.findByReaderNumber("2025/1")).thenReturn(Optional.of(reader));

        service.block("saga-1", COMMAND);

        verify(readerRepository, never()).saveAndFlush(any());
        verify(outbox, never()).publishEvent(anyString(), anyString(), any());
        verify(outbox).sendCommand("process.replies", "ReaderBlocked", "saga-1", COMMAND);
    }

    @Test
    void ensureClosedReaderIsRejected() {
        ReaderDetails reader = reader();
        reader.closeMembership();
        when(readerRepository.findByReaderNumber("2025/1")).thenReturn(Optional.of(reader));

        service.block("saga-1", COMMAND);

        verify(outbox)
                .sendCommand(
                        "process.replies",
                        "CommandRejected",
                        "saga-1",
                        new ReaderBlockRejection(
                                "BlockReader", "Membership of reader 2025/1 is CLOSED"));
    }

    @Test
    void ensureUnknownReaderIsRejected() {
        when(readerRepository.findByReaderNumber("2025/1")).thenReturn(Optional.empty());

        service.block("saga-1", COMMAND);

        verify(outbox)
                .sendCommand(
                        "process.replies",
                        "CommandRejected",
                        "saga-1",
                        new ReaderBlockRejection("BlockReader", "Reader 2025/1 does not exist"));
    }

    private static ReaderDetails reader() {
        return new ReaderDetails(
                new ReaderNumber(2025, 1),
                "reader1@example.org",
                "Reader Name",
                "2000-01-01",
                "919191919",
                true,
                false,
                false,
                null,
                List.of());
    }
}
