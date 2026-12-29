package pt.psoft.g1.psoftg1.contracts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

import au.com.dius.pact.consumer.MessagePactBuilder;
import au.com.dius.pact.consumer.junit5.PactConsumerTestExt;
import au.com.dius.pact.consumer.junit5.PactTestFor;
import au.com.dius.pact.consumer.junit5.ProviderType;
import au.com.dius.pact.core.model.PactSpecVersion;
import au.com.dius.pact.core.model.V4Interaction;
import au.com.dius.pact.core.model.V4Pact;
import au.com.dius.pact.core.model.annotations.Pact;
import au.com.dius.pact.core.model.annotations.PactDirectory;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import pt.psoft.g1.psoftg1.lostcopy.services.CopyCommand;
import pt.psoft.g1.psoftg1.lostcopy.services.LostCopyMessages;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaInstance;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaStatus;

@ExtendWith(PactConsumerTestExt.class)
@PactTestFor(
        providerName = "lms-lendings",
        providerType = ProviderType.ASYNCH,
        pactVersion = PactSpecVersion.V4)
@PactDirectory("../lms-lendings/src/test/resources/pacts")
class LostLendingRepliesContractTest {

    private static final String NUMBER = "\\d{4}/\\d+";

    private final LostCopyReplies replies = new LostCopyReplies();

    @Pact(consumer = "lms-library-process")
    V4Pact lendingClosedAsLost(MessagePactBuilder builder) {
        return builder.expectsToReceive("a LendingClosedAsLost reply")
                .withMetadata(
                        EnvelopeContract.route(
                                EnvelopeContract.COMMANDS, EnvelopeContract.REPLIES_KEY))
                .withContent(
                        EnvelopeContract.sagaEnvelope(
                                "LendingClosedAsLost",
                                payload ->
                                        payload.stringMatcher(
                                                        "lendingNumber",
                                                        NUMBER,
                                                        LostCopyReplies.LENDING)
                                                .stringType("copyId", LostCopyReplies.COPY)
                                                .stringType("isbn", LostCopyReplies.ISBN)
                                                .stringMatcher(
                                                        "readerNumber",
                                                        NUMBER,
                                                        LostCopyReplies.READER)))
                .toPact();
    }

    @Pact(consumer = "lms-library-process")
    V4Pact lendingReopened(MessagePactBuilder builder) {
        return builder.expectsToReceive("a LendingReopened reply")
                .withMetadata(
                        EnvelopeContract.route(
                                EnvelopeContract.COMMANDS, EnvelopeContract.REPLIES_KEY))
                .withContent(
                        EnvelopeContract.sagaEnvelope(
                                "LendingReopened",
                                payload ->
                                        payload.stringMatcher(
                                                "lendingNumber", NUMBER, LostCopyReplies.LENDING)))
                .toPact();
    }

    @Pact(consumer = "lms-library-process")
    V4Pact closeLendingAsLostRejected(MessagePactBuilder builder) {
        return builder.expectsToReceive("a CommandRejected reply to CloseLendingAsLost")
                .withMetadata(
                        EnvelopeContract.route(
                                EnvelopeContract.COMMANDS, EnvelopeContract.REPLIES_KEY))
                .withContent(
                        EnvelopeContract.sagaEnvelope(
                                "CommandRejected",
                                payload ->
                                        payload.stringValue("command", "CloseLendingAsLost")
                                                .stringType(
                                                        "reason", "Lending 2025/7 is not active")))
                .toPact();
    }

    @Test
    @PactTestFor(pactMethod = "lendingClosedAsLost")
    void ensureClosedLendingLeadsToMarkCopyLost(List<V4Interaction.AsynchronousMessage> messages) {
        SagaInstance saga = replies.sagaAt(LostCopyMessages.CLOSE_LENDING_AS_LOST);

        replies.deliver(messages);

        verify(replies.messaging)
                .send(
                        saga,
                        LostCopyMessages.MARK_COPY_LOST,
                        LostCopyMessages.MARK_COPY_LOST_KEY,
                        new CopyCommand(LostCopyReplies.COPY));
    }

    @Test
    @PactTestFor(pactMethod = "lendingReopened")
    void ensureReopenedLendingEndsTheSagaCompensated(
            List<V4Interaction.AsynchronousMessage> messages) {
        SagaInstance saga = replies.compensatingAt(LostCopyMessages.REOPEN_LENDING);

        replies.deliver(messages);

        assertThat(saga.getStatus()).isEqualTo(SagaStatus.COMPENSATED);
    }

    @Test
    @PactTestFor(pactMethod = "closeLendingAsLostRejected")
    void ensureRejectedClosureEndsTheSagaCompensated(
            List<V4Interaction.AsynchronousMessage> messages) {
        SagaInstance saga = replies.sagaAt(LostCopyMessages.CLOSE_LENDING_AS_LOST);

        replies.deliver(messages);

        assertThat(saga.getStatus()).isEqualTo(SagaStatus.COMPENSATED);
        assertThat(saga.getFailureReason()).isEqualTo("Lending 2025/7 is not active");
    }
}
