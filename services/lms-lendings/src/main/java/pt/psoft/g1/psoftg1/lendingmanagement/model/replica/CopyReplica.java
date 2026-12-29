package pt.psoft.g1.psoftg1.lendingmanagement.model.replica;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "COPY_REPLICA")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CopyReplica {

    @Id
    @Column(length = 32)
    private String copyId;

    @Column(nullable = false, length = 16)
    private String isbn;

    @Column(nullable = false)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private CopyStatus status;

    @Column(name = "source_version")
    private Long sourceVersion;

    @Version private Long version;

    public CopyReplica(String copyId, String isbn, String title, CopyStatus status) {
        this(copyId, isbn, title, status, null);
    }

    public CopyReplica(
            String copyId, String isbn, String title, CopyStatus status, Long sourceVersion) {
        if (copyId != null && isbn != null && title != null && status != null) {
            this.copyId = copyId;
            this.isbn = isbn;
            this.title = title;
            this.status = status;
            this.sourceVersion = sourceVersion;
        } else {
            throw new IllegalArgumentException(
                    "A copy replica needs its id, isbn, title and status");
        }
    }

    public void refresh(String title, CopyStatus status, long sourceVersion) {
        if (isNotOlder(sourceVersion)) {
            this.title = title;
            this.status = status;
            this.sourceVersion = sourceVersion;
        }
    }

    private boolean isNotOlder(long candidate) {
        return this.sourceVersion == null || candidate >= this.sourceVersion;
    }

    public boolean isAvailable() {
        return this.status == CopyStatus.AVAILABLE;
    }

    public boolean isLent() {
        return this.status == CopyStatus.LENT;
    }

    public void markLent() {
        this.status = transition(CopyStatus.AVAILABLE, CopyStatus.LENT);
    }

    public void markReturned() {
        this.status = transition(CopyStatus.LENT, CopyStatus.AVAILABLE);
    }

    private CopyStatus transition(CopyStatus expected, CopyStatus target) {
        if (this.status == expected) {
            return target;
        } else {
            throw new IllegalStateException(
                    "Copy " + this.copyId + " cannot move from " + this.status + " to " + target);
        }
    }
}
