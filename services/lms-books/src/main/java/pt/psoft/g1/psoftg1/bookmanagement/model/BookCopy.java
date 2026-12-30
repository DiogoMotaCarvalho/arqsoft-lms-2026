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

@Entity
@Table(
        name = "BOOK_COPY",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uc_book_copy_copy_id",
                    columnNames = {"COPY_ID"})
        })
public class BookCopy {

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

    public void lend() {
        this.status = transition(CopyStatus.AVAILABLE, CopyStatus.LENT);
    }

    public void giveBack() {
        this.status = transition(CopyStatus.LENT, CopyStatus.AVAILABLE);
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
