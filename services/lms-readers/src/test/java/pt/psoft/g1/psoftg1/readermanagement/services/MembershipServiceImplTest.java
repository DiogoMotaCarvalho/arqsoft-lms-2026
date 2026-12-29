package pt.psoft.g1.psoftg1.readermanagement.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
class MembershipServiceImplTest {

    private static final String SAGA_ID = "saga-1";

    private static final String READER_NUMBER = "2026/7";

    private static final String USER_ID = "manuel@gmail.com";

    private static final MembershipCommand COMMAND = new MembershipCommand(READER_NUMBER);

    @Mock private ReaderRepository readerRepository;

    @Mock private Outbox outbox;

    @InjectMocks private MembershipServiceImpl service;

    @Test
    void ensureActiveMembershipIsClosedAndAnnounced() {
        ReaderDetails reader = knownReader();

        service.close(SAGA_ID, COMMAND);

        assertThat(reader.getMembershipStatus()).isEqualTo(MembershipStatus.CLOSED);
        verify(outbox)
                .publishEvent(
                        MembershipMessages.STATUS_CHANGED_KEY,
                        MembershipMessages.READER_STATUS_CHANGED,
                        ReaderPayload.of(reader));
        verify(outbox)
                .sendCommand(
                        MembershipMessages.REPLIES_KEY,
                        MembershipMessages.MEMBERSHIP_CLOSED,
                        SAGA_ID,
                        new MembershipReply(READER_NUMBER, USER_ID, "CLOSED"));
    }

    @Test
    void ensureBlockedMembershipIsNotClosed() {
        ReaderDetails reader = knownReader();
        reader.block();

        service.close(SAGA_ID, COMMAND);

        assertThat(reader.getMembershipStatus()).isEqualTo(MembershipStatus.BLOCKED);
        verify(outbox, never()).publishEvent(any(), any(), any());
        verify(outbox)
                .sendCommand(
                        MembershipMessages.REPLIES_KEY,
                        MembershipMessages.COMMAND_REJECTED,
                        SAGA_ID,
                        new MembershipRejection(
                                MembershipMessages.CLOSE_MEMBERSHIP,
                                "Membership of reader 2026/7 is BLOCKED"));
    }

    @Test
    void ensureUnknownReaderIsRejected() {
        when(readerRepository.findByReaderNumber(READER_NUMBER)).thenReturn(Optional.empty());

        service.close(SAGA_ID, COMMAND);

        verify(outbox)
                .sendCommand(
                        MembershipMessages.REPLIES_KEY,
                        MembershipMessages.COMMAND_REJECTED,
                        SAGA_ID,
                        new MembershipRejection(
                                MembershipMessages.CLOSE_MEMBERSHIP, "Reader 2026/7 not found"));
    }

    @Test
    void ensureClosedMembershipIsReopenedAndAnnounced() {
        ReaderDetails reader = knownReader();
        reader.closeMembership();

        service.reopen(SAGA_ID, COMMAND);

        assertThat(reader.getMembershipStatus()).isEqualTo(MembershipStatus.ACTIVE);
        verify(outbox)
                .publishEvent(
                        MembershipMessages.STATUS_CHANGED_KEY,
                        MembershipMessages.READER_STATUS_CHANGED,
                        ReaderPayload.of(reader));
        verify(outbox)
                .sendCommand(
                        MembershipMessages.REPLIES_KEY,
                        MembershipMessages.MEMBERSHIP_REOPENED,
                        SAGA_ID,
                        new MembershipReply(READER_NUMBER, USER_ID, "ACTIVE"));
    }

    @Test
    void ensureActiveMembershipIsReportedAsReopenedWithoutChange() {
        knownReader();

        service.reopen(SAGA_ID, COMMAND);

        verify(outbox, never()).publishEvent(any(), any(), any());
        verify(outbox)
                .sendCommand(
                        MembershipMessages.REPLIES_KEY,
                        MembershipMessages.MEMBERSHIP_REOPENED,
                        SAGA_ID,
                        new MembershipReply(READER_NUMBER, USER_ID, "ACTIVE"));
    }

    @Test
    void ensureReopenOfAnUnknownReaderIsRejected() {
        when(readerRepository.findByReaderNumber(READER_NUMBER)).thenReturn(Optional.empty());

        service.reopen(SAGA_ID, COMMAND);

        verify(outbox)
                .sendCommand(
                        MembershipMessages.REPLIES_KEY,
                        MembershipMessages.COMMAND_REJECTED,
                        SAGA_ID,
                        new MembershipRejection(
                                MembershipMessages.REOPEN_MEMBERSHIP, "Reader 2026/7 not found"));
    }

    private ReaderDetails knownReader() {
        ReaderDetails reader =
                new ReaderDetails(
                        new ReaderNumber(2026, 7),
                        USER_ID,
                        "Manuel Coives",
                        "2000-01-01",
                        "919191919",
                        true,
                        false,
                        false,
                        null,
                        null);
        when(readerRepository.findByReaderNumber(READER_NUMBER)).thenReturn(Optional.of(reader));
        lenient().when(readerRepository.saveAndFlush(reader)).thenReturn(reader);
        return reader;
    }
}
