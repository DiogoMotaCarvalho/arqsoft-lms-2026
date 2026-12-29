package pt.psoft.g1.psoftg1.bookmanagement.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import pt.psoft.g1.psoftg1.bookmanagement.model.BookCopy;
import pt.psoft.g1.psoftg1.bookmanagement.services.BookCopyService;
import pt.psoft.g1.psoftg1.shared.api.ListResponse;

@Tag(name = "Book copies", description = "Endpoints for managing the physical copies of a Book")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/books/{isbn}/copies")
public class BookCopyController {

    private final BookCopyService bookCopyService;

    private final BookCopyViewMapper bookCopyViewMapper;

    @Operation(summary = "Registers a new copy of a Book")
    @PostMapping
    public ResponseEntity<BookCopyView> create(@PathVariable("isbn") String isbn) {
        BookCopy copy = bookCopyService.create(isbn);
        var copyUri =
                ServletUriComponentsBuilder.fromCurrentRequestUri()
                        .pathSegment(copy.getCopyId())
                        .build()
                        .toUri();
        return ResponseEntity.created(copyUri).body(bookCopyViewMapper.toBookCopyView(copy));
    }

    @Operation(summary = "Lists the copies of a Book")
    @GetMapping
    public ListResponse<BookCopyView> findByIsbn(@PathVariable("isbn") String isbn) {
        return new ListResponse<>(
                bookCopyViewMapper.toBookCopyView(bookCopyService.findByIsbn(isbn)));
    }
}
