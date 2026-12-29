package pt.psoft.g1.psoftg1.genreconsolidation.services;

import static pt.psoft.g1.psoftg1.genreconsolidation.services.GenreConsolidationMessages.*;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaInstance;
import pt.psoft.g1.psoftg1.sagamanagement.repositories.SagaInstanceRepository;
import pt.psoft.g1.psoftg1.sagamanagement.services.CommandFailure;
import pt.psoft.g1.psoftg1.sagamanagement.services.SagaDataMapper;
import pt.psoft.g1.psoftg1.sagamanagement.services.SagaDefinition;
import pt.psoft.g1.psoftg1.sagamanagement.services.SagaMessaging;
import pt.psoft.g1.psoftg1.shared.messaging.MessageCodec;
import pt.psoft.g1.psoftg1.shared.messaging.MessageEnvelope;

@Component
@RequiredArgsConstructor
public class GenreConsolidationSaga implements SagaDefinition {

    public static final String TYPE = "GenreConsolidation";

    private static final Logger LOG = LoggerFactory.getLogger(GenreConsolidationSaga.class);

    private final SagaMessaging messaging;

    private final SagaInstanceRepository sagaRepository;

    private final SagaDataMapper dataMapper;

    private final MessageCodec codec;

    @Transactional
    public SagaInstance start(String sourceGenreId, String targetGenreId) {
        GenreConsolidationData data = GenreConsolidationData.of(sourceGenreId, targetGenreId);
        SagaInstance saga = SagaInstance.start(TYPE, CONSOLIDATE_GENRE, dataMapper.toJson(data));
        messaging.send(saga, CONSOLIDATE_GENRE, CONSOLIDATE_GENRE_KEY, data.pair());
        return sagaRepository.save(saga);
    }

    @Override
    public String type() {
        return TYPE;
    }

    @Override
    public void onReply(SagaInstance saga, MessageEnvelope reply) {
        switch (reply.type()) {
            case GENRE_CONSOLIDATED ->
                    atStep(saga, reply, CONSOLIDATE_GENRE, () -> replaceInterests(saga, reply));
            case GENRE_INTEREST_REPLACED ->
                    atStep(saga, reply, REPLACE_GENRE_INTEREST, () -> finalizeMerge(saga, reply));
            case GENRE_MERGE_FINALIZED -> atStep(saga, reply, FINALIZE_GENRE_MERGE, saga::complete);
            case GENRE_CONSOLIDATION_REVERTED ->
                    atStep(saga, reply, REVERT_GENRE_CONSOLIDATION, saga::markCompensated);
            default -> LOG.warn("Ignored reply {} for saga {}", reply.type(), saga.getSagaId());
        }
    }

    @Override
    public void onFailure(SagaInstance saga, CommandFailure failure) {
        if (failure.command().equals(saga.getCurrentStep())) {
            compensate(saga, failure);
        } else {
            LOG.warn(
                    "Ignored failure of {} for saga {} at step {}",
                    failure.command(),
                    saga.getSagaId(),
                    saga.getCurrentStep());
        }
    }

    private void atStep(SagaInstance saga, MessageEnvelope reply, String step, Runnable action) {
        if (step.equals(saga.getCurrentStep())) {
            action.run();
        } else {
            LOG.warn(
                    "Ignored reply {} for saga {} at step {}",
                    reply.type(),
                    saga.getSagaId(),
                    saga.getCurrentStep());
        }
    }

    private void replaceInterests(SagaInstance saga, MessageEnvelope reply) {
        GenreConsolidatedReply consolidated = codec.payload(reply, GenreConsolidatedReply.class);
        GenreConsolidationData data =
                dataMapper
                        .read(saga, GenreConsolidationData.class)
                        .withMovedIsbns(consolidated.movedIsbns());
        dataMapper.write(saga, data);
        messaging.send(saga, REPLACE_GENRE_INTEREST, REPLACE_GENRE_INTEREST_KEY, data.pair());
    }

    private void finalizeMerge(SagaInstance saga, MessageEnvelope reply) {
        GenreInterestReplacedReply replaced =
                codec.payload(reply, GenreInterestReplacedReply.class);
        GenreConsolidationData data =
                dataMapper
                        .read(saga, GenreConsolidationData.class)
                        .withReadersUpdated(replaced.readersUpdated());
        dataMapper.write(saga, data);
        messaging.send(saga, FINALIZE_GENRE_MERGE, FINALIZE_GENRE_MERGE_KEY, data.pair());
    }

    private void compensate(SagaInstance saga, CommandFailure failure) {
        switch (failure.command()) {
            case CONSOLIDATE_GENRE -> {
                saga.compensate(failure.reason());
                saga.markCompensated();
            }
            case REPLACE_GENRE_INTEREST -> {
                saga.compensate(failure.reason());
                GenreConsolidationData data = dataMapper.read(saga, GenreConsolidationData.class);
                messaging.send(
                        saga,
                        REVERT_GENRE_CONSOLIDATION,
                        REVERT_GENRE_CONSOLIDATION_KEY,
                        data.revert());
            }
            default ->
                    LOG.error(
                            "Step {} of saga {} failed after the pivot and needs manual recovery: {}",
                            failure.command(),
                            saga.getSagaId(),
                            failure.reason());
        }
    }
}
