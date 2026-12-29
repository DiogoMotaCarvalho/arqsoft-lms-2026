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
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaInstance;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaStatus;

@ExtendWith(PactConsumerTestExt.class)
@PactTestFor(
        providerName = "lms-authnusers",
        providerType = ProviderType.ASYNCH,
        pactVersion = PactSpecVersion.V4)
@PactDirectory("../lms-authnusers/src/test/resources/pacts")
class AccountRepliesContractTest {

    private final ClosureReplyConsumer consumer = new ClosureReplyConsumer();

    @Pact(consumer = "lms-library-process")
    V4Pact userDisabled(MessagePactBuilder builder) {
        return builder.expectsToReceive("a UserDisabled reply")
                .withMetadata(EnvelopeContract.route(EnvelopeContract.COMMANDS, "process.replies"))
                .withContent(EnvelopeContract.envelope("UserDisabled", payload -> {}))
                .toPact();
    }

    @Test
    @PactTestFor(pactMethod = "userDisabled")
    void ensureUserDisabledCompletesTheClosure(List<V4Interaction.AsynchronousMessage> messages) {
        SagaInstance saga = consumer.sagaAt("DisableUser", ClosureReplyConsumer.USER_ID);

        consumer.deliver(messages);

        assertThat(saga.getStatus()).isEqualTo(SagaStatus.COMPLETED);
    }
}
