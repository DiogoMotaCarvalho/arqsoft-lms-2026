package pt.psoft.g1.psoftg1.contracts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

import au.com.dius.pact.consumer.MessagePactBuilder;
import au.com.dius.pact.consumer.dsl.PactDslJsonRootValue;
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
import pt.psoft.g1.psoftg1.membershipclosure.services.MembershipClosureData;
import pt.psoft.g1.psoftg1.membershipclosure.services.ReaderCommand;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaInstance;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaStatus;

@ExtendWith(PactConsumerTestExt.class)
@PactTestFor(
        providerName = "lms-lendings",
        providerType = ProviderType.ASYNCH,
        pactVersion = PactSpecVersion.V4)
@PactDirectory("../lms-lendings/src/test/resources/pacts")
class LendingRepliesContractTest {

    private final ClosureReplyConsumer consumer = new ClosureReplyConsumer();

    @Pact(consumer = "lms-library-process")
    V4Pact lendingSuspended(MessagePactBuilder builder) {
        return builder.expectsToReceive("a LendingSuspended reply")
                .withMetadata(EnvelopeContract.route(EnvelopeContract.COMMANDS, "process.replies"))
                .withContent(EnvelopeContract.envelope("LendingSuspended", payload -> {}))
                .toPact();
    }

    @Pact(consumer = "lms-library-process")
    V4Pact lendingSuspensionRejected(MessagePactBuilder builder) {
        return builder.expectsToReceive("a LendingSuspensionRejected reply")
                .withMetadata(EnvelopeContract.route(EnvelopeContract.COMMANDS, "process.replies"))
                .withContent(
                        EnvelopeContract.envelope(
                                "LendingSuspensionRejected",
                                payload ->
                                        payload.stringType(
                                                        "reason", "Reader 2026/7 has active loans")
                                                .eachLike(
                                                        "activeLoans",
                                                        PactDslJsonRootValue.stringMatcher(
                                                                "\\d{4}/\\d+", "2026/10"),
                                                        1)))
                .toPact();
    }

    @Pact(consumer = "lms-library-process")
    V4Pact lendingResumed(MessagePactBuilder builder) {
        return builder.expectsToReceive("a LendingResumed reply")
                .withMetadata(EnvelopeContract.route(EnvelopeContract.COMMANDS, "process.replies"))
                .withContent(EnvelopeContract.envelope("LendingResumed", payload -> {}))
                .toPact();
    }

    @Test
    @PactTestFor(pactMethod = "lendingSuspended")
    void ensureLendingSuspendedClosesTheMembership(
            List<V4Interaction.AsynchronousMessage> messages) {
        SagaInstance saga = consumer.sagaAt("SuspendLending", null);

        consumer.deliver(messages);

        verify(consumer.messaging())
                .send(
                        saga,
                        "CloseMembership",
                        "readers.membership.close",
                        new ReaderCommand(ClosureReplyConsumer.READER_NUMBER));
    }

    @Test
    @PactTestFor(pactMethod = "lendingSuspensionRejected")
    void ensureLendingSuspensionRejectedEndsCompensatedWithTheLoans(
            List<V4Interaction.AsynchronousMessage> messages) {
        SagaInstance saga = consumer.sagaAt("SuspendLending", null);

        consumer.deliver(messages);

        assertThat(saga.getStatus()).isEqualTo(SagaStatus.COMPENSATED);
        assertThat(saga.getFailureReason()).isEqualTo("Reader 2026/7 has active loans");
        assertThat(consumer.dataMapper().read(saga, MembershipClosureData.class).activeLoans())
                .hasSize(1);
    }

    @Test
    @PactTestFor(pactMethod = "lendingResumed")
    void ensureLendingResumedEndsCompensated(List<V4Interaction.AsynchronousMessage> messages) {
        SagaInstance saga = consumer.compensatingAt("ResumeLending");

        consumer.deliver(messages);

        assertThat(saga.getStatus()).isEqualTo(SagaStatus.COMPENSATED);
    }
}
