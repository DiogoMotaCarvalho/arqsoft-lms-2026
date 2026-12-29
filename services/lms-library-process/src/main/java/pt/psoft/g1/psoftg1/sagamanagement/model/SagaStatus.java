package pt.psoft.g1.psoftg1.sagamanagement.model;

public enum SagaStatus {
    STARTED,
    COMPLETED,
    COMPENSATING,
    COMPENSATED;

    public boolean isFinished() {
        return this == COMPLETED || this == COMPENSATED;
    }
}
