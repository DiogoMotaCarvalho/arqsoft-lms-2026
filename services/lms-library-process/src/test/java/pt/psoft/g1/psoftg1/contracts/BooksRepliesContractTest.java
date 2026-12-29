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
        providerName = "lms-books",
        providerType = ProviderType.ASYNCH,
        pactVersion = PactSpecVersion.V4)
@PactDirectory("../lms-books/src/test/resources/pacts")
class BooksRepliesContractTest {

    @Mock private ProcessedMessageRepository processedMessages;

    @Mock private SagaInstanceRepository sagaRepository;

    @Mock private SagaMessaging messaging;

    @Pact(consumer = "lms-library-process")
    V4Pact genreConsolidated(MessagePactBuilder builder) {
        return builder.expectsToReceive("a GenreConsolidated reply")
                .withMetadata(reply())
                .withContent(
                        EnvelopeContract.sagaEnvelope(
                                GENRE_CONSOLIDATED,
                                payload ->
                                        payload.array("movedIsbns")
                                                .stringType(SagaReplies.ISBN)
                                                .closeArray()))
                .toPact();
    }

    @Pact(consumer = "lms-library-process")
    V4Pact genreMergeFinalized(MessagePactBuilder builder) {
        return builder.expectsToReceive("a GenreMergeFinalized reply")
                .withMetadata(reply())
                .withContent(EnvelopeContract.sagaEnvelope(GENRE_MERGE_FINALIZED, payload -> {}))
                .toPact();
    }

    @Pact(consumer = "lms-library-process")
    V4Pact genreConsolidationReverted(MessagePactBuilder builder) {
        return builder.expectsToReceive("a GenreConsolidationReverted reply")
                .withMetadata(reply())
                .withContent(
                        EnvelopeContract.sagaEnvelope(GENRE_CONSOLIDATION_REVERTED, payload -> {}))
                .toPact();
    }

    @Pact(consumer = "lms-library-process")
    V4Pact consolidateGenreRejected(MessagePactBuilder builder) {
        return builder.expectsToReceive("a CommandRejected reply to ConsolidateGenre")
                .withMetadata(reply())
                .withContent(
                        EnvelopeContract.sagaEnvelope(
                                "CommandRejected",
                                payload ->
                                        payload.stringValue("command", CONSOLIDATE_GENRE)
                                                .stringType(
                                                        "reason",
                                                        "Genre Romance or Thriller does not exist")))
                .toPact();
    }

    @Test
    @PactTestFor(pactMethod = "genreConsolidated")
    void ensureGenreConsolidatedRecordsTheMovedBooksAndReplacesInterests(
            List<V4Interaction.AsynchronousMessage> messages) {
        SagaInstance saga = givenSagaAt(SagaReplies.sagaAt(CONSOLIDATE_GENRE));

        receive(messages);

        verify(messaging).send(eq(saga), eq(REPLACE_GENRE_INTEREST), any(), any());
        assertThat(SagaReplies.DATA.read(saga, GenreConsolidationData.class).movedIsbns())
                .containsExactly(SagaReplies.ISBN);
    }

    @Test
    @PactTestFor(pactMethod = "genreMergeFinalized")
    void ensureGenreMergeFinalizedCompletesTheSaga(
            List<V4Interaction.AsynchronousMessage> messages) {
        SagaInstance saga = givenSagaAt(SagaReplies.sagaAt(FINALIZE_GENRE_MERGE));

        receive(messages);

        assertThat(saga.getStatus()).isEqualTo(SagaStatus.COMPLETED);
    }

    @Test
    @PactTestFor(pactMethod = "genreConsolidationReverted")
    void ensureGenreConsolidationRevertedEndsTheCompensation(
            List<V4Interaction.AsynchronousMessage> messages) {
        SagaInstance saga = givenSagaAt(SagaReplies.compensatingAt(REVERT_GENRE_CONSOLIDATION));

        receive(messages);

        assertThat(saga.getStatus()).isEqualTo(SagaStatus.COMPENSATED);
    }

    @Test
    @PactTestFor(pactMethod = "consolidateGenreRejected")
    void ensureRejectedConsolidationCompensatesTheSaga(
            List<V4Interaction.AsynchronousMessage> messages) {
        SagaInstance saga = givenSagaAt(SagaReplies.sagaAt(CONSOLIDATE_GENRE));

        receive(messages);

        assertThat(saga.getStatus()).isEqualTo(SagaStatus.COMPENSATED);
        assertThat(saga.getFailureReason()).isEqualTo("Genre Romance or Thriller does not exist");
    }

    private SagaInstance givenSagaAt(SagaInstance saga) {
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
