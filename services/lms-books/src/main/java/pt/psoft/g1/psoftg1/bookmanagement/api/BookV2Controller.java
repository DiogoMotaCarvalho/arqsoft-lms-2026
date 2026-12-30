package pt.psoft.g1.psoftg1.bookmanagement.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pt.psoft.g1.psoftg1.bookmanagement.services.BookService;

@Tag(name = "Books v2", description = "Version 2 of the Book endpoints")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v2/books")
public class BookV2Controller {

    private final BookService bookService;

    private final BookViewMapper bookViewMapper;

    @Operation(summary = "Gets a specific Book by isbn, with the genre in genreName")
    @GetMapping(value = "/{isbn}")
    public ResponseEntity<BookV2View> findByIsbn(@PathVariable final String isbn) {
        final var book = bookService.findByIsbn(isbn);
        return ResponseEntity.ok()
                .eTag(Long.toString(book.getVersion()))
                .body(bookViewMapper.toBookV2View(book));
    }
}
