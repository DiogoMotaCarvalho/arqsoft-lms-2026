package pt.psoft.g1.psoftg1.lostcopy.services;

import static pt.psoft.g1.psoftg1.lostcopy.services.LostCopyMessages.*;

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
public class LostCopySaga implements SagaDefinition {

    public static final String TYPE = "LostCopy";

    private static final Logger LOG = LoggerFactory.getLogger(LostCopySaga.class);

    private final SagaMessaging messaging;

    private final SagaInstanceRepository sagaRepository;

    private final SagaDataMapper dataMapper;

    private final MessageCodec codec;

    @Transactional
    public SagaInstance start(String lendingNumber) {
        LostCopyData data = LostCopyData.of(lendingNumber);
        SagaInstance saga =
                SagaInstance.start(TYPE, CLOSE_LENDING_AS_LOST, dataMapper.toJson(data));
        messaging.send(saga, CLOSE_LENDING_AS_LOST, CLOSE_LENDING_AS_LOST_KEY, data.lending());
        return sagaRepository.save(saga);
    }

    @Override
    public String type() {
        return TYPE;
    }

    @Override
    public void onReply(SagaInstance saga, MessageEnvelope reply) {
        switch (reply.type()) {
            case LENDING_CLOSED_AS_LOST ->
                    atStep(saga, reply, CLOSE_LENDING_AS_LOST, () -> markCopyLost(saga, reply));
            case COPY_MARKED_LOST -> atStep(saga, reply, MARK_COPY_LOST, () -> blockReader(saga));
            case READER_BLOCKED -> atStep(saga, reply, BLOCK_READER, saga::complete);
            case LOST_COPY_RESTORED ->
                    atStep(saga, reply, RESTORE_LOST_COPY, () -> reopenLending(saga));
            case LENDING_REOPENED -> atStep(saga, reply, REOPEN_LENDING, saga::markCompensated);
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

    private void markCopyLost(SagaInstance saga, MessageEnvelope reply) {
        LostCopyData closed = codec.payload(reply, LostCopyData.class);
        LostCopyData data = dataMapper.read(saga, LostCopyData.class).withClosedLending(closed);
        dataMapper.write(saga, data);
        messaging.send(saga, MARK_COPY_LOST, MARK_COPY_LOST_KEY, data.copy());
    }

    private void blockReader(SagaInstance saga) {
        LostCopyData data = dataMapper.read(saga, LostCopyData.class);
        messaging.send(saga, BLOCK_READER, BLOCK_READER_KEY, data.reader());
    }

    private void reopenLending(SagaInstance saga) {
        LostCopyData data = dataMapper.read(saga, LostCopyData.class);
        messaging.send(saga, REOPEN_LENDING, REOPEN_LENDING_KEY, data.lending());
    }

    private void compensate(SagaInstance saga, CommandFailure failure) {
        switch (failure.command()) {
            case CLOSE_LENDING_AS_LOST -> {
                saga.compensate(failure.reason());
                saga.markCompensated();
            }
            case MARK_COPY_LOST -> {
                saga.compensate(failure.reason());
                reopenLending(saga);
            }
            case BLOCK_READER -> {
                saga.compensate(failure.reason());
                LostCopyData data = dataMapper.read(saga, LostCopyData.class);
                messaging.send(saga, RESTORE_LOST_COPY, RESTORE_LOST_COPY_KEY, data.copy());
            }
            default ->
                    LOG.error(
                            "Compensation step {} of saga {} failed and needs manual recovery: {}",
                            failure.command(),
                            saga.getSagaId(),
                            failure.reason());
        }
    }
}
