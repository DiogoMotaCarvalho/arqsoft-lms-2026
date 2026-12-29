package pt.psoft.g1.psoftg1.contracts;

import java.util.List;
import pt.psoft.g1.psoftg1.authormanagement.model.Author;
import pt.psoft.g1.psoftg1.bookmanagement.model.Book;
import pt.psoft.g1.psoftg1.genremanagement.model.Genre;

final class BookFixture {

    static final String ISBN = "9782826012092";

    private BookFixture() {}

    static Book book() {
        return bookOf(new Genre("Infantil"));
    }

    static Book bookOf(Genre genre) {
        return new Book(
                ISBN,
                "O Inspetor Max",
                "Um cão detetive",
                genre,
                List.of(new Author("Manuel Antonio Pina", "Poeta", null)),
                null);
    }
}
