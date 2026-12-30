package pt.psoft.g1.psoftg1.bookmanagement.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import lombok.Getter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Entity
@Table(
        name = "BOOK_COPY",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uc_book_copy_copy_id",
                    columnNames = {"COPY_ID"})
        })
public class BookCopy {

    private static final Logger LOG = LoggerFactory.getLogger(BookCopy.class);

    private static final long SEQUENCES_PER_YEAR = 1_000_000_000L;

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    private Long pk;

    @Getter
    @Column(name = "COPY_ID", nullable = false, updatable = false, length = 32)
    private String copyId;

    @Embedded private Isbn isbn;

    @Getter
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private CopyStatus status;

    @Column(name = "LAST_LENDING_NUMBER", length = 32)
    private String lastLendingNumber;

    @Version @Getter private Long version;

    protected BookCopy() {
        // required by JPA
    }

    public BookCopy(String isbn, int sequence) {
        if (sequence > 0) {
            this.isbn = new Isbn(isbn);
            this.copyId = isbn + "-" + sequence;
            this.status = CopyStatus.AVAILABLE;
        } else {
            throw new IllegalArgumentException("Copy sequence must be positive");
        }
    }

    public String getIsbn() {
        return this.isbn.toString();
    }

    public void lendFor(String lendingNumber) {
        if (follows(lendingNumber)) {
            this.lastLendingNumber = lendingNumber;
            this.status = unlessLost(CopyStatus.LENT);
        } else {
            LOG.debug(
                    "Copy {} ignores the creation of the older lending {}", copyId, lendingNumber);
        }
    }

    public void giveBackFrom(String lendingNumber) {
        if (lendingNumber.equals(this.lastLendingNumber) || follows(lendingNumber)) {
            this.lastLendingNumber = lendingNumber;
            this.status = unlessLost(CopyStatus.AVAILABLE);
        } else {
            LOG.debug("Copy {} ignores the return of the older lending {}", copyId, lendingNumber);
        }
    }

    private boolean follows(String lendingNumber) {
        return this.lastLendingNumber == null
                || order(lendingNumber) > order(this.lastLendingNumber);
    }

    private static long order(String lendingNumber) {
        String[] parts = lendingNumber.split("/");
        return Long.parseLong(parts[0]) * SEQUENCES_PER_YEAR + Long.parseLong(parts[1]);
    }

    private CopyStatus unlessLost(CopyStatus target) {
        if (this.status != CopyStatus.LOST) {
            return target;
        } else {
            throw new IllegalStateException(
                    "Copy " + this.copyId + " cannot move from " + this.status + " to " + target);
        }
    }

    public void markLost() {
        if (this.status != CopyStatus.LOST) {
            this.status = CopyStatus.LOST;
        } else {
            throw new IllegalStateException("Copy " + this.copyId + " is already lost");
        }
    }

    public void restoreLost() {
        this.status = transition(CopyStatus.LOST, CopyStatus.LENT);
    }

    public boolean isLost() {
        return this.status == CopyStatus.LOST;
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
