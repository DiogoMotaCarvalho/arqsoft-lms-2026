package pt.psoft.g1.psoftg1.contracts;

import static org.mockito.Mockito.verify;

import au.com.dius.pact.consumer.MessagePactBuilder;
import au.com.dius.pact.consumer.dsl.DslPart;
import au.com.dius.pact.consumer.junit5.PactConsumerTestExt;
import au.com.dius.pact.consumer.junit5.PactTestFor;
import au.com.dius.pact.consumer.junit5.ProviderType;
import au.com.dius.pact.core.model.PactSpecVersion;
import au.com.dius.pact.core.model.V4Interaction;
import au.com.dius.pact.core.model.V4Pact;
import au.com.dius.pact.core.model.annotations.Pact;
import au.com.dius.pact.core.model.annotations.PactDirectory;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import pt.psoft.g1.psoftg1.readermanagement.infrastructure.messaging.MembershipCommandsListener;
import pt.psoft.g1.psoftg1.readermanagement.services.MembershipCommand;
import pt.psoft.g1.psoftg1.readermanagement.services.MembershipService;
import pt.psoft.g1.psoftg1.shared.messaging.IdempotentConsumer;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.ProcessedMessageRepository;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith({MockitoExtension.class, PactConsumerTestExt.class})
@PactTestFor(
        providerName = "lms-library-process",
        providerType = ProviderType.ASYNCH,
        pactVersion = PactSpecVersion.V4)
@PactDirectory("../lms-library-process/src/test/resources/pacts")
class MembershipCommandsContractTest {

    private static final String READER_NUMBER = "2026/7";

    private static final String SAGA_ID = "0b8f5c3e-6d1a-4f2b-9c7e-2a4d6f8b1c3e";

    @Mock private ProcessedMessageRepository processedMessages;

    @Mock private MembershipService membershipService;

    private MembershipCommandsListener listener;

    @BeforeEach
    void setUp() {
        MessageCodec codec = new MessageCodec(JsonMapper.builder().build());
        Clock clock = Clock.fixed(Instant.parse("2026-12-29T10:15:30Z"), ZoneOffset.UTC);
        listener =
                new MembershipCommandsListener(
                        new IdempotentConsumer(processedMessages, codec, clock),
                        codec,
                        membershipService);
    }

    @Pact(consumer = "lms-readers")
    V4Pact closeMembership(MessagePactBuilder builder) {
        return builder.expectsToReceive("a CloseMembership command")
                .withMetadata(
                        EnvelopeContract.route(
                                EnvelopeContract.COMMANDS, "readers.membership.close"))
                .withContent(command("CloseMembership"))
                .toPact();
    }

    @Pact(consumer = "lms-readers")
    V4Pact reopenMembership(MessagePactBuilder builder) {
        return builder.expectsToReceive("a ReopenMembership command")
                .withMetadata(
                        EnvelopeContract.route(
                                EnvelopeContract.COMMANDS, "readers.membership.reopen"))
                .withContent(command("ReopenMembership"))
                .toPact();
    }

    @Test
    @PactTestFor(pactMethod = "closeMembership")
    void ensureCloseMembershipClosesTheMembership(
            List<V4Interaction.AsynchronousMessage> messages) {
        listener.onMessage(amqpMessage(messages));

        verify(membershipService).close(SAGA_ID, new MembershipCommand(READER_NUMBER));
    }

    @Test
    @PactTestFor(pactMethod = "reopenMembership")
    void ensureReopenMembershipReopensTheMembership(
            List<V4Interaction.AsynchronousMessage> messages) {
        listener.onMessage(amqpMessage(messages));

        verify(membershipService).reopen(SAGA_ID, new MembershipCommand(READER_NUMBER));
    }

    private static DslPart command(String type) {
        return EnvelopeContract.envelope(
                type,
                payload -> payload.stringMatcher("readerNumber", "\\d{4}/\\d+", READER_NUMBER));
    }

    private static Message amqpMessage(List<V4Interaction.AsynchronousMessage> messages) {
        return new Message(messages.get(0).contentsAsBytes(), new MessageProperties());
    }
}
