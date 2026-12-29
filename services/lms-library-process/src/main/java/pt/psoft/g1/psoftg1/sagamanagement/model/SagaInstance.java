package pt.psoft.g1.psoftg1.sagamanagement.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "SAGA_INSTANCE")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SagaInstance {

    @Id
    @Column(length = 36, updatable = false)
    private String sagaId;

    @Column(nullable = false, updatable = false, length = 64)
    private String type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private SagaStatus status;

    @Column(nullable = false, length = 64)
    private String currentStep;

    @Column(name = "data", columnDefinition = "text")
    private String payload;

    @Column(length = 1024)
    private String failureReason;

    @Column(nullable = false, updatable = false)
    private Instant startedAt;

    @Column(nullable = false)
    private Instant updatedAt;

    @Version private Long version;

    private SagaInstance(String type, String firstStep, String payload) {
        if (isPresent(type) && isPresent(firstStep)) {
            this.sagaId = UUID.randomUUID().toString();
            this.type = type;
            this.currentStep = firstStep;
            this.payload = payload;
            this.status = SagaStatus.STARTED;
            this.startedAt = Instant.now();
            this.updatedAt = this.startedAt;
        } else {
            throw new IllegalArgumentException("A saga needs a type and a first step");
        }
    }

    public static SagaInstance start(String type, String firstStep, String payload) {
        return new SagaInstance(type, firstStep, payload);
    }

    public void advanceTo(String step) {
        if (isFinished()) {
            throw notAllowedFrom(SagaStatus.STARTED);
        } else {
            this.currentStep = step;
            touch();
        }
    }

    public void recordData(String data) {
        if (isFinished()) {
            throw notAllowedFrom(SagaStatus.STARTED);
        } else {
            this.payload = data;
            touch();
        }
    }

    public boolean isFinished() {
        return this.status.isFinished();
    }

    public void complete() {
        this.status = transition(SagaStatus.STARTED, SagaStatus.COMPLETED);
    }

    public void compensate(String reason) {
        this.status = transition(SagaStatus.STARTED, SagaStatus.COMPENSATING);
        this.failureReason = reason;
    }

    public void markCompensated() {
        this.status = transition(SagaStatus.COMPENSATING, SagaStatus.COMPENSATED);
    }

    private static boolean isPresent(String value) {
        return value != null && !value.isBlank();
    }

    private SagaStatus transition(SagaStatus expected, SagaStatus target) {
        if (this.status == expected) {
            touch();
            return target;
        } else {
            throw notAllowedFrom(expected);
        }
    }

    private void touch() {
        this.updatedAt = Instant.now();
    }

    private IllegalStateException notAllowedFrom(SagaStatus expected) {
        return new IllegalStateException(
                "Saga " + this.sagaId + " is " + this.status + ", expected " + expected);
    }
}
