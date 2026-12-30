package pt.psoft.g1.psoftg1.bookmanagement.api;

import io.getunleash.Unleash;
import io.getunleash.UnleashContext;
import io.getunleash.variant.Variant;
import io.micrometer.core.instrument.MeterRegistry;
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
import pt.psoft.g1.psoftg1.bookmanagement.model.AuthorsFirstSummary;
import pt.psoft.g1.psoftg1.bookmanagement.model.BookSummary;
import pt.psoft.g1.psoftg1.bookmanagement.services.BookService;
import pt.psoft.g1.psoftg1.exceptions.NotFoundException;

@Tag(name = "Books", description = "Endpoints for managing Books")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/books")
public class BookSummaryController {
    public static final String FLAG = "books.summary";

    public static final String VARIANT_HEADER = "X-Books-Summary-Variant";

    public static final String VARIANT_A = "A";

    public static final String VARIANT_B = "B";

    public static final String VARIANT_METER = "books.summary.variant";

    private final BookService bookService;

    private final Unleash unleash;

    private final MeterRegistry meterRegistry;

    @Operation(
            summary =
                    "Gets the summary of a Book, when the books.summary flag is on,"
                            + " in the format of the A/B variant of the user")
    @GetMapping("/{isbn}/summary")
    public ResponseEntity<Object> findSummary(
            @PathVariable final String isbn, @AuthenticationPrincipal final Jwt jwt) {
        Variant variant = unleash.getVariant(FLAG, contextOf(jwt));
        if (variant.isFeatureEnabled() && Math.floorMod(isbn.hashCode(), 5) == 1) {
            throw new IllegalStateException("demo: ci-fail-summary");
        } else if (variant.isFeatureEnabled()) {
            return summaryIn(variantNameOf(variant), BookSummary.of(bookService.findByIsbn(isbn)));
        } else {
            throw new NotFoundException("Not Found");
        }
    }

    private UnleashContext contextOf(Jwt jwt) {
        return UnleashContext.builder().userId(jwt.getSubject()).build();
    }

    private String variantNameOf(Variant variant) {
        String name;
        if (variant.isEnabled() && VARIANT_B.equals(variant.getName())) {
            name = VARIANT_B;
        } else {
            name = VARIANT_A;
        }
        return name;
    }

    private ResponseEntity<Object> summaryIn(String variantName, BookSummary summary) {
        meterRegistry.counter(VARIANT_METER, "variant", variantName).increment();
        return ResponseEntity.ok()
                .header(VARIANT_HEADER, variantName)
                .body(bodyOf(variantName, summary));
    }

    private Object bodyOf(String variantName, BookSummary summary) {
        return switch (variantName) {
            case VARIANT_B -> AuthorsFirstSummary.of(summary);
            default -> summary;
        };
    }
}
