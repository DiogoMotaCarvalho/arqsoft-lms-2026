package pt.psoft.g1.psoftg1.contracts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static pt.psoft.g1.psoftg1.genreconsolidation.services.GenreConsolidationMessages.*;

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
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pt.psoft.g1.psoftg1.genreconsolidation.services.GenreConsolidationData;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaInstance;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaStatus;
import pt.psoft.g1.psoftg1.sagamanagement.repositories.SagaInstanceRepository;
import pt.psoft.g1.psoftg1.sagamanagement.services.SagaMessaging;
import pt.psoft.g1.psoftg1.shared.messaging.ProcessedMessageRepository;

@ExtendWith({MockitoExtension.class, PactConsumerTestExt.class})
@PactTestFor(
        providerName = "lms-readers",
        providerType = ProviderType.ASYNCH,
        pactVersion = PactSpecVersion.V4)
@PactDirectory("../lms-readers/src/test/resources/pacts")
class ReadersRepliesContractTest {

    @Mock private ProcessedMessageRepository processedMessages;

    @Mock private SagaInstanceRepository sagaRepository;

    @Mock private SagaMessaging messaging;

    @Pact(consumer = "lms-library-process")
    V4Pact genreInterestReplaced(MessagePactBuilder builder) {
        return builder.expectsToReceive("a GenreInterestReplaced reply")
                .withMetadata(reply())
                .withContent(
                        EnvelopeContract.sagaEnvelope(
                                GENRE_INTEREST_REPLACED,
                                payload -> payload.integerType("readersUpdated", 1)))
                .toPact();
    }

    @Pact(consumer = "lms-library-process")
    V4Pact replaceGenreInterestRejected(MessagePactBuilder builder) {
        return builder.expectsToReceive("a CommandRejected reply to ReplaceGenreInterest")
                .withMetadata(reply())
                .withContent(
                        EnvelopeContract.sagaEnvelope(
                                "CommandRejected",
                                payload ->
                                        payload.stringValue("command", REPLACE_GENRE_INTEREST)
                                                .stringType(
                                                        "reason",
                                                        "Source and target genres must differ")))
                .toPact();
    }

    @Test
    @PactTestFor(pactMethod = "genreInterestReplaced")
    void ensureGenreInterestReplacedRecordsTheReadersAndFinalizesTheMerge(
            List<V4Interaction.AsynchronousMessage> messages) {
        SagaInstance saga = givenSagaAt(REPLACE_GENRE_INTEREST);

        receive(messages);

        verify(messaging).send(eq(saga), eq(FINALIZE_GENRE_MERGE), any(), any());
        assertThat(SagaReplies.DATA.read(saga, GenreConsolidationData.class).readersUpdated())
                .isEqualTo(1);
    }

    @Test
    @PactTestFor(pactMethod = "replaceGenreInterestRejected")
    void ensureRejectedInterestReplacementRevertsTheConsolidation(
            List<V4Interaction.AsynchronousMessage> messages) {
        SagaInstance saga = givenSagaAt(REPLACE_GENRE_INTEREST);

        receive(messages);

        verify(messaging)
                .send(
                        eq(saga),
                        eq(REVERT_GENRE_CONSOLIDATION),
                        eq(REVERT_GENRE_CONSOLIDATION_KEY),
                        any());
        assertThat(saga.getStatus()).isEqualTo(SagaStatus.COMPENSATING);
    }

    private SagaInstance givenSagaAt(String step) {
        SagaInstance saga = SagaReplies.sagaAt(step);
        when(sagaRepository.findBySagaId(EnvelopeContract.SAGA_ID)).thenReturn(Optional.of(saga));
        return saga;
    }

    private void receive(List<V4Interaction.AsynchronousMessage> messages) {
        SagaReplies.listener(processedMessages, sagaRepository, messaging)
                .onMessage(SagaReplies.amqpMessage(messages.get(0).contentsAsBytes()));
    }

    private static Map<String, Object> reply() {
        return EnvelopeContract.route(EnvelopeContract.COMMANDS, EnvelopeContract.REPLIES_KEY);
    }
}
