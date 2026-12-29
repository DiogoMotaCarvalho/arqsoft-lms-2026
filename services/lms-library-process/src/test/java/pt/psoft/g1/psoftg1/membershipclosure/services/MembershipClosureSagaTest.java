package pt.psoft.g1.psoftg1.membershipclosure.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static pt.psoft.g1.psoftg1.membershipclosure.services.MembershipClosureMessages.*;

import java.time.Instant;
import java.util.List;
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
class MembershipClosureSagaTest {

    private static final String READER_NUMBER = "2026/7";

    private static final String USER_ID = "manuel@gmail.com";

    private static final ReaderCommand READER = new ReaderCommand(READER_NUMBER);

    @Mock private SagaMessaging messaging;

    @Mock private SagaInstanceRepository sagaRepository;

    @Spy private SagaDataMapper dataMapper = new SagaDataMapper(JsonMapper.builder().build());

    @Spy private MessageCodec codec = new MessageCodec(JsonMapper.builder().build());

    @InjectMocks private MembershipClosureSaga closure;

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
        saga = closure.start(READER_NUMBER);
    }

    @Test
    void ensureStartSendsSuspendLendingToLendings() {
        assertThat(saga.getType()).isEqualTo(MembershipClosureSaga.TYPE);
        assertThat(saga.getCurrentStep()).isEqualTo(SUSPEND_LENDING);
        verify(messaging).send(saga, SUSPEND_LENDING, SUSPEND_LENDING_KEY, READER);
        verify(sagaRepository).save(saga);
    }

    @Test
    void ensureHappyPathClosesTheMembershipDisablesTheUserAndCompletes() {
        closure.onReply(saga, reply(LENDING_SUSPENDED, READER));
        closure.onReply(saga, reply(MEMBERSHIP_CLOSED, membership("CLOSED")));
        closure.onReply(saga, reply(USER_DISABLED, Map.of("username", USER_ID)));

        verify(messaging).send(saga, CLOSE_MEMBERSHIP, CLOSE_MEMBERSHIP_KEY, READER);
        verify(messaging).send(saga, DISABLE_USER, DISABLE_USER_KEY, new UserCommand(USER_ID));
        assertThat(saga.getStatus()).isEqualTo(SagaStatus.COMPLETED);
        MembershipClosureData data = dataMapper.read(saga, MembershipClosureData.class);
        assertThat(data.userId()).isEqualTo(USER_ID);
        assertThat(data.activeLoans()).isEmpty();
    }

    @Test
    void ensureReaderWithActiveLoansEndsCompensatedWithTheLoans() {
        closure.onReply(
                saga,
                reply(
                        LENDING_SUSPENSION_REJECTED,
                        Map.of(
                                "command",
                                SUSPEND_LENDING,
                                "reason",
                                "Reader 2026/7 has active loans",
                                "readerNumber",
                                READER_NUMBER,
                                "activeLoans",
                                List.of("2026/10", "2026/11"))));

        assertThat(saga.getStatus()).isEqualTo(SagaStatus.COMPENSATED);
        assertThat(saga.getFailureReason()).isEqualTo("Reader 2026/7 has active loans");
        assertThat(dataMapper.read(saga, MembershipClosureData.class).activeLoans())
                .containsExactly("2026/10", "2026/11");
        verify(messaging, never()).send(saga, CLOSE_MEMBERSHIP, CLOSE_MEMBERSHIP_KEY, READER);
    }

    @Test
    void ensureRejectedSuspensionEndsCompensatedWithoutFurtherCommands() {
        closure.onFailure(saga, new CommandFailure(SUSPEND_LENDING, "Reader 2026/7 not found"));

        assertThat(saga.getStatus()).isEqualTo(SagaStatus.COMPENSATED);
        assertThat(saga.getFailureReason()).isEqualTo("Reader 2026/7 not found");
        verify(messaging, never()).send(any(), anyString(), anyString(), any(UserCommand.class));
    }

    @Test
    void ensureFailedClosureResumesLending() {
        closure.onReply(saga, reply(LENDING_SUSPENDED, READER));

        closure.onFailure(saga, new CommandFailure(CLOSE_MEMBERSHIP, "Membership is BLOCKED"));

        verify(messaging).send(saga, RESUME_LENDING, RESUME_LENDING_KEY, READER);
        assertThat(saga.getStatus()).isEqualTo(SagaStatus.COMPENSATING);
    }

    @Test
    void ensureFailedDisableReopensTheMembershipThenResumesLendingInReverseOrder() {
        closure.onReply(saga, reply(LENDING_SUSPENDED, READER));
        closure.onReply(saga, reply(MEMBERSHIP_CLOSED, membership("CLOSED")));

        closure.onFailure(saga, new CommandFailure(DISABLE_USER, "db down"));

        verify(messaging).send(saga, REOPEN_MEMBERSHIP, REOPEN_MEMBERSHIP_KEY, READER);
        assertThat(saga.getStatus()).isEqualTo(SagaStatus.COMPENSATING);
        assertThat(saga.getFailureReason()).isEqualTo("db down");

        closure.onReply(saga, reply(MEMBERSHIP_REOPENED, membership("ACTIVE")));

        verify(messaging).send(saga, RESUME_LENDING, RESUME_LENDING_KEY, READER);
        assertThat(saga.getStatus()).isEqualTo(SagaStatus.COMPENSATING);

        closure.onReply(saga, reply(LENDING_RESUMED, READER));

        assertThat(saga.getStatus()).isEqualTo(SagaStatus.COMPENSATED);
        assertThat(saga.getFailureReason()).isEqualTo("db down");
    }

    @Test
    void ensureReplyForAnotherStepIsIgnored() {
        closure.onReply(saga, reply(USER_DISABLED, Map.of("username", USER_ID)));

        assertThat(saga.getStatus()).isEqualTo(SagaStatus.STARTED);
        assertThat(saga.getCurrentStep()).isEqualTo(SUSPEND_LENDING);
    }

    @Test
    void ensureFailureOfAnotherStepIsIgnored() {
        closure.onFailure(saga, new CommandFailure(DISABLE_USER, "late"));

        assertThat(saga.getStatus()).isEqualTo(SagaStatus.STARTED);
    }

    @Test
    void ensureFailedCompensationKeepsTheSagaCompensating() {
        closure.onReply(saga, reply(LENDING_SUSPENDED, READER));
        closure.onFailure(saga, new CommandFailure(CLOSE_MEMBERSHIP, "Membership is BLOCKED"));

        closure.onFailure(saga, new CommandFailure(RESUME_LENDING, "db down"));

        assertThat(saga.getStatus()).isEqualTo(SagaStatus.COMPENSATING);
        assertThat(saga.getCurrentStep()).isEqualTo(RESUME_LENDING);
    }

    private static Map<String, String> membership(String status) {
        return Map.of("readerNumber", READER_NUMBER, "userId", USER_ID, "status", status);
    }

    private MessageEnvelope reply(String type, Object payload) {
        return codec.envelope(type, saga.getSagaId(), payload, Instant.now());
    }
}
