package pt.psoft.g1.psoftg1.bookmanagement.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class AuthorsFirstSummaryTest {
    private final BookSummary summary =
            new BookSummary("9782826012092", "Encantos", List.of("Maria José"), "Fantasia", "Text");

    @Test
    void ensureTheValuesOfTheCurrentSummaryAreKept() {
        AuthorsFirstSummary result = AuthorsFirstSummary.of(summary);

        assertEquals(summary.isbn(), result.isbn());
        assertEquals(summary.title(), result.title());
        assertEquals(summary.authors(), result.authors());
        assertEquals(summary.genre(), result.genre());
        assertEquals(summary.excerpt(), result.excerpt());
    }

    @Test
    void ensureAuthorsAndGenreComeFirstInTheJson() {
        String json = new ObjectMapper().writeValueAsString(AuthorsFirstSummary.of(summary));

        assertEquals(
                "{\"authors\":[\"Maria José\"],\"genre\":\"Fantasia\",\"title\":\"Encantos\","
                        + "\"isbn\":\"9782826012092\",\"excerpt\":\"Text\"}",
                json);
    }
}
