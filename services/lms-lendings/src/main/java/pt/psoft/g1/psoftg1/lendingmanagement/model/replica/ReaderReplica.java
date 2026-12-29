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
import org.hibernate.annotations.ColumnDefault;

@Entity
@Table(name = "READER_REPLICA")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ReaderReplica {

    @Id
    @Column(length = 16)
    private String readerNumber;

    @Column(nullable = false)
    private String userId;

    private String phoneNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private MembershipStatus status;

    @Column(name = "source_version")
    private Long sourceVersion;

    @ColumnDefault("false")
    @Column(name = "lending_suspended", nullable = false)
    private boolean lendingSuspended;

    @Version private Long version;

    public ReaderReplica(
            String readerNumber, String userId, String phoneNumber, MembershipStatus status) {
        this(readerNumber, userId, phoneNumber, status, null);
    }

    public ReaderReplica(
            String readerNumber,
            String userId,
            String phoneNumber,
            MembershipStatus status,
            Long sourceVersion) {
        if (readerNumber != null && userId != null && status != null) {
            this.readerNumber = readerNumber;
            this.userId = userId;
            this.phoneNumber = phoneNumber;
            this.status = status;
            this.sourceVersion = sourceVersion;
        } else {
            throw new IllegalArgumentException(
                    "A reader replica needs its reader number, user id and status");
        }
    }

    public void refresh(
            String userId, String phoneNumber, MembershipStatus status, long sourceVersion) {
        if (isNotOlder(sourceVersion)) {
            this.userId = userId;
            this.phoneNumber = phoneNumber;
            this.status = status;
            this.sourceVersion = sourceVersion;
        }
    }

    private boolean isNotOlder(long candidate) {
        return this.sourceVersion == null || candidate >= this.sourceVersion;
    }

    public boolean canBorrow() {
        return this.status == MembershipStatus.ACTIVE && !this.lendingSuspended;
    }

    public void suspendLending() {
        this.lendingSuspended = true;
    }

    public void resumeLending() {
        this.lendingSuspended = false;
    }
}
