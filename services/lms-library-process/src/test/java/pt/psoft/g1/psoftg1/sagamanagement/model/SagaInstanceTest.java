package pt.psoft.g1.psoftg1.sagamanagement.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class SagaInstanceTest {

    private static final String TYPE = "MembershipClosure";

    private static final String PAYLOAD = "{\"readerNumber\":\"2026/1\"}";

    @Test
    void ensureNewSagaIsStartedAtItsFirstStep() {
        SagaInstance saga = SagaInstance.start(TYPE, "SuspendLending", PAYLOAD);

        assertEquals(SagaStatus.STARTED, saga.getStatus());
        assertEquals("SuspendLending", saga.getCurrentStep());
        assertEquals(TYPE, saga.getType());
        assertEquals(PAYLOAD, saga.getPayload());
        assertNotNull(saga.getSagaId());
        assertNotNull(saga.getStartedAt());
    }

    @Test
    void ensureEachSagaHasItsOwnId() {
        assertNotEquals(
                SagaInstance.start(TYPE, "SuspendLending", PAYLOAD).getSagaId(),
                SagaInstance.start(TYPE, "SuspendLending", PAYLOAD).getSagaId());
    }

    @Test
    void ensureTypeIsRequired() {
        assertThrows(
                IllegalArgumentException.class,
                () -> SagaInstance.start(" ", "SuspendLending", PAYLOAD));
    }

    @Test
    void ensureFirstStepIsRequired() {
        assertThrows(IllegalArgumentException.class, () -> SagaInstance.start(TYPE, null, PAYLOAD));
    }

    @Test
    void ensureStartedSagaAdvancesToNextStep() {
        SagaInstance saga = SagaInstance.start(TYPE, "SuspendLending", PAYLOAD);

        saga.advanceTo("CloseMembership");

        assertEquals("CloseMembership", saga.getCurrentStep());
        assertEquals(SagaStatus.STARTED, saga.getStatus());
    }

    @Test
    void ensureStartedSagaCompletes() {
        SagaInstance saga = SagaInstance.start(TYPE, "SuspendLending", PAYLOAD);

        saga.complete();

        assertEquals(SagaStatus.COMPLETED, saga.getStatus());
    }

    @Test
    void ensureCompletedSagaCannotAdvance() {
        SagaInstance saga = SagaInstance.start(TYPE, "SuspendLending", PAYLOAD);
        saga.complete();

        assertThrows(IllegalStateException.class, () -> saga.advanceTo("CloseMembership"));
    }

    @Test
    void ensureFailedStepStartsCompensationWithReason() {
        SagaInstance saga = SagaInstance.start(TYPE, "SuspendLending", PAYLOAD);

        saga.compensate("reader has active lendings");

        assertEquals(SagaStatus.COMPENSATING, saga.getStatus());
        assertEquals("reader has active lendings", saga.getFailureReason());
    }

    @Test
    void ensureCompensatingSagaEndsCompensated() {
        SagaInstance saga = SagaInstance.start(TYPE, "SuspendLending", PAYLOAD);
        saga.compensate("rejected");

        saga.markCompensated();

        assertEquals(SagaStatus.COMPENSATED, saga.getStatus());
    }

    @Test
    void ensureStartedSagaCannotBeMarkedCompensated() {
        SagaInstance saga = SagaInstance.start(TYPE, "SuspendLending", PAYLOAD);

        assertThrows(IllegalStateException.class, saga::markCompensated);
    }

    @Test
    void ensureCompensatingSagaCannotComplete() {
        SagaInstance saga = SagaInstance.start(TYPE, "SuspendLending", PAYLOAD);
        saga.compensate("rejected");

        assertThrows(IllegalStateException.class, saga::complete);
    }
}
