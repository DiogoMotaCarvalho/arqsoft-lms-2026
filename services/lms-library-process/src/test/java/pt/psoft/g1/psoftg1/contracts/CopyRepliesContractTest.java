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
import pt.psoft.g1.psoftg1.lostcopy.services.LendingCommand;
import pt.psoft.g1.psoftg1.lostcopy.services.LostCopyMessages;
import pt.psoft.g1.psoftg1.lostcopy.services.ReaderCommand;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaInstance;

@ExtendWith(PactConsumerTestExt.class)
@PactTestFor(
        providerName = "lms-books",
        providerType = ProviderType.ASYNCH,
        pactVersion = PactSpecVersion.V4)
@PactDirectory("../lms-books/src/test/resources/pacts")
class CopyRepliesContractTest {

    private final LostCopyReplies replies = new LostCopyReplies();

    @Pact(consumer = "lms-library-process")
    V4Pact copyMarkedLost(MessagePactBuilder builder) {
        return copyReply(builder, "a CopyMarkedLost reply", "CopyMarkedLost");
    }

    @Pact(consumer = "lms-library-process")
    V4Pact lostCopyRestored(MessagePactBuilder builder) {
        return copyReply(builder, "a LostCopyRestored reply", "LostCopyRestored");
    }

    @Test
    @PactTestFor(pactMethod = "copyMarkedLost")
    void ensureLostCopyLeadsToBlockReader(List<V4Interaction.AsynchronousMessage> messages) {
        SagaInstance saga = replies.sagaAt(LostCopyMessages.MARK_COPY_LOST);

        replies.deliver(messages);

        verify(replies.messaging)
                .send(
                        saga,
                        LostCopyMessages.BLOCK_READER,
                        LostCopyMessages.BLOCK_READER_KEY,
                        new ReaderCommand(LostCopyReplies.READER));
    }

    @Test
    @PactTestFor(pactMethod = "lostCopyRestored")
    void ensureRestoredCopyLeadsToReopenLending(List<V4Interaction.AsynchronousMessage> messages) {
        SagaInstance saga = replies.compensatingAt(LostCopyMessages.RESTORE_LOST_COPY);

        replies.deliver(messages);

        verify(replies.messaging)
                .send(
                        saga,
                        LostCopyMessages.REOPEN_LENDING,
                        LostCopyMessages.REOPEN_LENDING_KEY,
                        new LendingCommand(LostCopyReplies.LENDING));
    }

    private static V4Pact copyReply(MessagePactBuilder builder, String description, String type) {
        return builder.expectsToReceive(description)
                .withMetadata(
                        EnvelopeContract.route(
                                EnvelopeContract.COMMANDS, EnvelopeContract.REPLIES_KEY))
                .withContent(
                        EnvelopeContract.sagaEnvelope(
                                type,
                                payload -> payload.stringType("copyId", LostCopyReplies.COPY)))
                .toPact();
    }
}
