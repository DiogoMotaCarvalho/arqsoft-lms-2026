package pt.psoft.g1.psoftg1.contracts;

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
import pt.psoft.g1.psoftg1.membershipclosure.services.ReaderCommand;
import pt.psoft.g1.psoftg1.membershipclosure.services.UserCommand;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaInstance;

@ExtendWith(PactConsumerTestExt.class)
@PactTestFor(
        providerName = "lms-readers",
        providerType = ProviderType.ASYNCH,
        pactVersion = PactSpecVersion.V4)
@PactDirectory("../lms-readers/src/test/resources/pacts")
class MembershipRepliesContractTest {

    private final ClosureReplyConsumer consumer = new ClosureReplyConsumer();

    @Pact(consumer = "lms-library-process")
    V4Pact membershipClosed(MessagePactBuilder builder) {
        return builder.expectsToReceive("a MembershipClosed reply")
                .withMetadata(EnvelopeContract.route(EnvelopeContract.COMMANDS, "process.replies"))
                .withContent(
                        EnvelopeContract.envelope(
                                "MembershipClosed",
                                payload ->
                                        payload.stringType("userId", ClosureReplyConsumer.USER_ID)))
                .toPact();
    }

    @Pact(consumer = "lms-library-process")
    V4Pact membershipReopened(MessagePactBuilder builder) {
        return builder.expectsToReceive("a MembershipReopened reply")
                .withMetadata(EnvelopeContract.route(EnvelopeContract.COMMANDS, "process.replies"))
                .withContent(EnvelopeContract.envelope("MembershipReopened", payload -> {}))
                .toPact();
    }

    @Test
    @PactTestFor(pactMethod = "membershipClosed")
    void ensureMembershipClosedDisablesTheUser(List<V4Interaction.AsynchronousMessage> messages) {
        SagaInstance saga = consumer.sagaAt("CloseMembership", null);

        consumer.deliver(messages);

        verify(consumer.messaging())
                .send(
                        saga,
                        "DisableUser",
                        "users.account.disable",
                        new UserCommand(ClosureReplyConsumer.USER_ID));
    }

    @Test
    @PactTestFor(pactMethod = "membershipReopened")
    void ensureMembershipReopenedResumesLending(List<V4Interaction.AsynchronousMessage> messages) {
        SagaInstance saga = consumer.compensatingAt("ReopenMembership");

        consumer.deliver(messages);

        verify(consumer.messaging())
                .send(
                        saga,
                        "ResumeLending",
                        "lendings.reader.resume",
                        new ReaderCommand(ClosureReplyConsumer.READER_NUMBER));
    }
}
