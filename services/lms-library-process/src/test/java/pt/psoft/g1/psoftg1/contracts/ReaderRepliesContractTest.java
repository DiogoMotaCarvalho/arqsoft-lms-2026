package pt.psoft.g1.psoftg1.contracts;

import static org.assertj.core.api.Assertions.assertThat;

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
import pt.psoft.g1.psoftg1.lostcopy.services.LostCopyMessages;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaInstance;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaStatus;

@ExtendWith(PactConsumerTestExt.class)
@PactTestFor(
        providerName = "lms-readers",
        providerType = ProviderType.ASYNCH,
        pactVersion = PactSpecVersion.V4)
@PactDirectory("../lms-readers/src/test/resources/pacts")
class ReaderRepliesContractTest {

    private final LostCopyReplies replies = new LostCopyReplies();

    @Pact(consumer = "lms-library-process")
    V4Pact readerBlocked(MessagePactBuilder builder) {
        return builder.expectsToReceive("a ReaderBlocked reply")
                .withMetadata(
                        EnvelopeContract.route(
                                EnvelopeContract.COMMANDS, EnvelopeContract.REPLIES_KEY))
                .withContent(
                        EnvelopeContract.sagaEnvelope(
                                "ReaderBlocked",
                                payload ->
                                        payload.stringMatcher(
                                                "readerNumber",
                                                "\\d{4}/\\d+",
                                                LostCopyReplies.READER)))
                .toPact();
    }

    @Test
    @PactTestFor(pactMethod = "readerBlocked")
    void ensureBlockedReaderCompletesTheSaga(List<V4Interaction.AsynchronousMessage> messages) {
        SagaInstance saga = replies.sagaAt(LostCopyMessages.BLOCK_READER);

        replies.deliver(messages);

        assertThat(saga.getStatus()).isEqualTo(SagaStatus.COMPLETED);
    }
}
