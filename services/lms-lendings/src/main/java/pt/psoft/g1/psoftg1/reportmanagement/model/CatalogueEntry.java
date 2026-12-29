package pt.psoft.g1.psoftg1.reportmanagement.model;

import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("book_catalogue")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CatalogueEntry {

    @Id private String isbn;

    private String title;

    @Indexed private String genre;

    private List<String> authors = List.of();

    private String description;

    private Long sourceVersion;

    public CatalogueEntry(String isbn, String title) {
        if (isbn != null) {
            this.isbn = isbn;
            this.title = title;
        } else {
            throw new IllegalArgumentException("A catalogue entry needs its isbn");
        }
    }

    public void entitle(String title) {
        if (this.title == null) {
            this.title = title;
        }
    }

    public void describe(
            String title, String genre, List<String> authors, String description, long version) {
        if (sourceVersion == null || version >= sourceVersion) {
            this.title = title;
            this.genre = genre;
            this.authors = List.copyOf(authors);
            this.description = description;
            this.sourceVersion = version;
        }
    }

    public void reclassify(String genre) {
        this.genre = genre;
    }
}
