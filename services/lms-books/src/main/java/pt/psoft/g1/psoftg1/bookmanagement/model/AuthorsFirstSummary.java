package pt.psoft.g1.psoftg1.bookmanagement.model;

import java.util.List;

public record AuthorsFirstSummary(
        List<String> authors, String genre, String title, String isbn, String excerpt) {
    public static AuthorsFirstSummary of(BookSummary summary) {
        return new AuthorsFirstSummary(
                summary.authors(),
                summary.genre(),
                summary.title(),
                summary.isbn(),
                summary.excerpt());
    }
}
