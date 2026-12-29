package pt.psoft.g1.psoftg1.lostcopy.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static pt.psoft.g1.psoftg1.lostcopy.services.LostCopyMessages.*;

import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaInstance;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaStatus;
import pt.psoft.g1.psoftg1.sagamanagement.repositories.SagaInstanceRepository;
import pt.psoft.g1.psoftg1.sagamanagement.services.CommandFailure;
import pt.psoft.g1.psoftg1.sagamanagement.services.SagaDataMapper;
import pt.psoft.g1.psoftg1.sagamanagement.services.SagaMessaging;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.MessageEnvelope;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class LostCopySagaTest {

    private static final String LENDING = "2025/7";

    private static final String COPY = "9782826012092-1";

    private static final String ISBN = "9782826012092";

    private static final String READER = "2025/3";

    private static final Map<String, Object> CLOSED =
            Map.of("lendingNumber", LENDING, "copyId", COPY, "isbn", ISBN, "readerNumber", READER);

    @Mock private SagaMessaging messaging;

    @Mock private SagaInstanceRepository sagaRepository;

    @Spy private SagaDataMapper dataMapper = new SagaDataMapper(JsonMapper.builder().build());

    @Spy private MessageCodec codec = new MessageCodec(JsonMapper.builder().build());

    @InjectMocks private LostCopySaga lostCopy;

    private SagaInstance saga;

    @BeforeEach
    void setUp() {
        doAnswer(
                        invocation -> {
                            invocation
                                    .<SagaInstance>getArgument(0)
                                    .advanceTo(invocation.getArgument(1));
                            return null;
                        })
                .when(messaging)
                .send(any(), anyString(), anyString(), any());
        when(sagaRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        saga = lostCopy.start(LENDING);
    }

    @Test
    void ensureStartSendsCloseLendingAsLostToLendings() {
        assertThat(saga.getType()).isEqualTo(LostCopySaga.TYPE);
        assertThat(saga.getCurrentStep()).isEqualTo(CLOSE_LENDING_AS_LOST);
        verify(messaging)
                .send(
                        saga,
                        CLOSE_LENDING_AS_LOST,
                        CLOSE_LENDING_AS_LOST_KEY,
                        new LendingCommand(LENDING));
        verify(sagaRepository).save(saga);
    }

    @Test
    void ensureHappyPathMarksTheCopyLostBlocksTheReaderAndCompletes() {
        lostCopy.onReply(saga, reply(LENDING_CLOSED_AS_LOST, CLOSED));
        lostCopy.onReply(saga, reply(COPY_MARKED_LOST, Map.of("copyId", COPY)));
        lostCopy.onReply(saga, reply(READER_BLOCKED, Map.of("readerNumber", READER)));

        verify(messaging).send(saga, MARK_COPY_LOST, MARK_COPY_LOST_KEY, new CopyCommand(COPY));
        verify(messaging).send(saga, BLOCK_READER, BLOCK_READER_KEY, new ReaderCommand(READER));
        assertThat(saga.getStatus()).isEqualTo(SagaStatus.COMPLETED);
        assertThat(dataMapper.read(saga, LostCopyData.class))
                .isEqualTo(new LostCopyData(LENDING, COPY, ISBN, READER));
    }

    @Test
    void ensureRejectedClosureEndsCompensatedWithoutFurtherCommands() {
        lostCopy.onFailure(saga, new CommandFailure(CLOSE_LENDING_AS_LOST, "not active"));

        assertThat(saga.getStatus()).isEqualTo(SagaStatus.COMPENSATED);
        assertThat(saga.getFailureReason()).isEqualTo("not active");
        verify(messaging, never()).send(any(), anyString(), anyString(), any(CopyCommand.class));
    }

    @Test
    void ensureFailedCopyStepReopensTheLending() {
        lostCopy.onReply(saga, reply(LENDING_CLOSED_AS_LOST, CLOSED));

        lostCopy.onFailure(saga, new CommandFailure(MARK_COPY_LOST, "copy is lost"));

        verify(messaging)
                .send(saga, REOPEN_LENDING, REOPEN_LENDING_KEY, new LendingCommand(LENDING));
        assertThat(saga.getStatus()).isEqualTo(SagaStatus.COMPENSATING);
        assertThat(saga.getFailureReason()).isEqualTo("copy is lost");
    }

    @Test
    void ensureFailedReaderStepRestoresTheCopyThenReopensTheLending() {
        lostCopy.onReply(saga, reply(LENDING_CLOSED_AS_LOST, CLOSED));
        lostCopy.onReply(saga, reply(COPY_MARKED_LOST, Map.of("copyId", COPY)));

        lostCopy.onFailure(saga, new CommandFailure(BLOCK_READER, "db down"));
        lostCopy.onReply(saga, reply(LOST_COPY_RESTORED, Map.of("copyId", COPY)));

        verify(messaging)
                .send(saga, RESTORE_LOST_COPY, RESTORE_LOST_COPY_KEY, new CopyCommand(COPY));
        verify(messaging)
                .send(saga, REOPEN_LENDING, REOPEN_LENDING_KEY, new LendingCommand(LENDING));
        assertThat(saga.getStatus()).isEqualTo(SagaStatus.COMPENSATING);
        assertThat(saga.getFailureReason()).isEqualTo("db down");
    }

    @Test
    void ensureReopenReplyEndsTheSagaCompensated() {
        lostCopy.onReply(saga, reply(LENDING_CLOSED_AS_LOST, CLOSED));
        lostCopy.onFailure(saga, new CommandFailure(MARK_COPY_LOST, "copy is lost"));

        lostCopy.onReply(saga, reply(LENDING_REOPENED, Map.of("lendingNumber", LENDING)));

        assertThat(saga.getStatus()).isEqualTo(SagaStatus.COMPENSATED);
    }

    @Test
    void ensureReplyForAnotherStepIsIgnored() {
        lostCopy.onReply(saga, reply(READER_BLOCKED, Map.of("readerNumber", READER)));

        assertThat(saga.getStatus()).isEqualTo(SagaStatus.STARTED);
        assertThat(saga.getCurrentStep()).isEqualTo(CLOSE_LENDING_AS_LOST);
    }

    @Test
    void ensureUnknownReplyIsIgnored() {
        lostCopy.onReply(saga, reply("SomethingElse", Map.of()));

        assertThat(saga.getStatus()).isEqualTo(SagaStatus.STARTED);
    }

    @Test
    void ensureFailureOfAnotherStepIsIgnored() {
        lostCopy.onFailure(saga, new CommandFailure(BLOCK_READER, "late"));

        assertThat(saga.getStatus()).isEqualTo(SagaStatus.STARTED);
    }

    @Test
    void ensureFailedCompensationStepKeepsTheSagaCompensating() {
        lostCopy.onReply(saga, reply(LENDING_CLOSED_AS_LOST, CLOSED));
        lostCopy.onFailure(saga, new CommandFailure(MARK_COPY_LOST, "copy is lost"));

        lostCopy.onFailure(saga, new CommandFailure(REOPEN_LENDING, "db down"));

        assertThat(saga.getStatus()).isEqualTo(SagaStatus.COMPENSATING);
        assertThat(saga.getCurrentStep()).isEqualTo(REOPEN_LENDING);
    }

    private MessageEnvelope reply(String type, Object payload) {
        return codec.envelope(type, saga.getSagaId(), payload, Instant.now());
    }
}
