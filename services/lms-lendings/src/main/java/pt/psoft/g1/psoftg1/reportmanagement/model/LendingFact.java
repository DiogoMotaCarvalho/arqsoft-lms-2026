package pt.psoft.g1.psoftg1.reportmanagement.model;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("lending_facts")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LendingFact {

    @Id private String lendingNumber;

    @Indexed private String isbn;

    private String title;

    @Indexed private String genre;

    private List<String> authors = List.of();

    private String description;

    @Indexed private LocalDate startDate;

    private int startYear;

    private int startMonth;

    private LocalDate returnedDate;

    private Long durationInDays;

    private Instant sourceOccurredAt;

    private Instant projectedAt;

    public LendingFact(String lendingNumber, String isbn, LocalDate startDate) {
        if (lendingNumber != null && isbn != null && startDate != null) {
            this.lendingNumber = lendingNumber;
            this.isbn = isbn;
            this.startDate = startDate;
            this.startYear = startDate.getYear();
            this.startMonth = startDate.getMonthValue();
        } else {
            throw new IllegalArgumentException(
                    "A lending fact needs its lending number, isbn and start date");
        }
    }

    public void returnedOn(LocalDate returnedDate) {
        if (returnedDate != null) {
            this.returnedDate = returnedDate;
            this.durationInDays = ChronoUnit.DAYS.between(startDate, returnedDate);
        }
    }

    public void entitle(String title) {
        if (this.title == null) {
            this.title = title;
        }
    }

    public void describe(CatalogueEntry entry) {
        if (entry.getTitle() != null) {
            this.title = entry.getTitle();
        }
        this.genre = entry.getGenre();
        this.authors = entry.getAuthors();
        this.description = entry.getDescription();
    }

    public void reclassify(String genre) {
        this.genre = genre;
    }

    public void projected(Instant sourceOccurredAt, Instant projectedAt) {
        this.sourceOccurredAt = sourceOccurredAt;
        this.projectedAt = projectedAt;
    }
}
