package pt.psoft.g1.psoftg1.bookmanagement.api;

import io.getunleash.Unleash;
import io.getunleash.UnleashContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pt.psoft.g1.psoftg1.bookmanagement.model.BookSummary;
import pt.psoft.g1.psoftg1.bookmanagement.services.BookService;
import pt.psoft.g1.psoftg1.exceptions.NotFoundException;

@Tag(name = "Books", description = "Endpoints for managing Books")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/books")
public class BookSummaryController {
    public static final String FLAG = "books.summary";

    private final BookService bookService;

    private final Unleash unleash;

    @Operation(summary = "Gets the summary of a Book, when the books.summary flag is on")
    @GetMapping("/{isbn}/summary")
    public ResponseEntity<BookSummary> findSummary(
            @PathVariable final String isbn, @AuthenticationPrincipal final Jwt jwt) {
        if (unleash.isEnabled(FLAG, contextOf(jwt))) {
            return ResponseEntity.ok(BookSummary.of(bookService.findByIsbn(isbn)));
        } else {
            throw new NotFoundException("Not Found");
        }
    }

    private UnleashContext contextOf(Jwt jwt) {
        return UnleashContext.builder().userId(jwt.getSubject()).build();
    }
}
