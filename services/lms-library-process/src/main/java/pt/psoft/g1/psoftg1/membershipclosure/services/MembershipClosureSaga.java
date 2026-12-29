package pt.psoft.g1.psoftg1.membershipclosure.services;

import static pt.psoft.g1.psoftg1.membershipclosure.services.MembershipClosureMessages.*;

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
public class MembershipClosureSaga implements SagaDefinition {

    public static final String TYPE = "MembershipClosure";

    private static final Logger LOG = LoggerFactory.getLogger(MembershipClosureSaga.class);

    private final SagaMessaging messaging;

    private final SagaInstanceRepository sagaRepository;

    private final SagaDataMapper dataMapper;

    private final MessageCodec codec;

    @Transactional
    public SagaInstance start(String readerNumber) {
        MembershipClosureData data = MembershipClosureData.of(readerNumber);
        SagaInstance saga = SagaInstance.start(TYPE, SUSPEND_LENDING, dataMapper.toJson(data));
        messaging.send(saga, SUSPEND_LENDING, SUSPEND_LENDING_KEY, data.reader());
        return sagaRepository.save(saga);
    }

    @Override
    public String type() {
        return TYPE;
    }

    @Override
    public void onReply(SagaInstance saga, MessageEnvelope reply) {
        switch (reply.type()) {
            case LENDING_SUSPENDED ->
                    atStep(saga, reply, SUSPEND_LENDING, () -> closeMembership(saga));
            case LENDING_SUSPENSION_REJECTED ->
                    atStep(saga, reply, SUSPEND_LENDING, () -> refuseClosure(saga, reply));
            case MEMBERSHIP_CLOSED ->
                    atStep(saga, reply, CLOSE_MEMBERSHIP, () -> disableUser(saga, reply));
            case USER_DISABLED -> atStep(saga, reply, DISABLE_USER, saga::complete);
            case MEMBERSHIP_REOPENED ->
                    atStep(saga, reply, REOPEN_MEMBERSHIP, () -> resumeLending(saga));
            case LENDING_RESUMED -> atStep(saga, reply, RESUME_LENDING, saga::markCompensated);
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

    private void closeMembership(SagaInstance saga) {
        MembershipClosureData data = dataMapper.read(saga, MembershipClosureData.class);
        messaging.send(saga, CLOSE_MEMBERSHIP, CLOSE_MEMBERSHIP_KEY, data.reader());
    }

    private void refuseClosure(SagaInstance saga, MessageEnvelope reply) {
        LendingSuspensionRejectedReply rejected =
                codec.payload(reply, LendingSuspensionRejectedReply.class);
        dataMapper.write(
                saga,
                dataMapper
                        .read(saga, MembershipClosureData.class)
                        .withActiveLoans(rejected.activeLoans()));
        saga.compensate(rejected.reason());
        saga.markCompensated();
    }

    private void disableUser(SagaInstance saga, MessageEnvelope reply) {
        MembershipClosedReply closed = codec.payload(reply, MembershipClosedReply.class);
        MembershipClosureData data =
                dataMapper.read(saga, MembershipClosureData.class).withUserId(closed.userId());
        dataMapper.write(saga, data);
        messaging.send(saga, DISABLE_USER, DISABLE_USER_KEY, data.user());
    }

    private void resumeLending(SagaInstance saga) {
        MembershipClosureData data = dataMapper.read(saga, MembershipClosureData.class);
        messaging.send(saga, RESUME_LENDING, RESUME_LENDING_KEY, data.reader());
    }

    private void compensate(SagaInstance saga, CommandFailure failure) {
        switch (failure.command()) {
            case SUSPEND_LENDING -> {
                saga.compensate(failure.reason());
                saga.markCompensated();
            }
            case CLOSE_MEMBERSHIP -> {
                saga.compensate(failure.reason());
                resumeLending(saga);
            }
            case DISABLE_USER -> {
                saga.compensate(failure.reason());
                MembershipClosureData data = dataMapper.read(saga, MembershipClosureData.class);
                messaging.send(saga, REOPEN_MEMBERSHIP, REOPEN_MEMBERSHIP_KEY, data.reader());
            }
            default ->
                    LOG.error(
                            "Compensation {} of saga {} failed and needs manual recovery: {}",
                            failure.command(),
                            saga.getSagaId(),
                            failure.reason());
        }
    }
}
