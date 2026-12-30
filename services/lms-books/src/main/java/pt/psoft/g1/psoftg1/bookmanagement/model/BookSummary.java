package pt.psoft.g1.psoftg1.bookmanagement.model;

import java.util.List;
import pt.psoft.g1.psoftg1.authormanagement.model.Author;

public record BookSummary(
        String isbn, String title, List<String> authors, String genre, String excerpt) {
    public static final int EXCERPT_LENGTH = 200;

    public static BookSummary of(Book book) {
        return new BookSummary(
                book.getIsbn(),
                book.getTitle().toString(),
                book.getAuthors().stream().map(Author::getName).toList(),
                book.getGenre().toString(),
                excerptOf(book.description));
    }

    private static String excerptOf(Description description) {
        String text = "";
        if (description != null && description.toString() != null) {
            text = shorten(description.toString());
        }
        return text;
    }

    private static String shorten(String text) {
        String excerpt = text;
        if (text.length() > EXCERPT_LENGTH) {
            excerpt = text.substring(0, EXCERPT_LENGTH) + "...";
        }
        return excerpt;
    }
}
