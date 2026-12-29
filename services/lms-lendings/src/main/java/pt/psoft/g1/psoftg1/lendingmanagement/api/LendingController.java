package pt.psoft.g1.psoftg1.lendingmanagement.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import pt.psoft.g1.psoftg1.exceptions.NotFoundException;
import pt.psoft.g1.psoftg1.lendingmanagement.model.Lending;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.ReaderReplica;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.ReaderReplicaRepository;
import pt.psoft.g1.psoftg1.lendingmanagement.services.CreateLendingRequest;
import pt.psoft.g1.psoftg1.lendingmanagement.services.LendingService;
import pt.psoft.g1.psoftg1.lendingmanagement.services.SearchLendingQuery;
import pt.psoft.g1.psoftg1.lendingmanagement.services.SetLendingReturnedRequest;
import pt.psoft.g1.psoftg1.shared.api.ListResponse;
import pt.psoft.g1.psoftg1.shared.services.ConcurrencyService;
import pt.psoft.g1.psoftg1.shared.services.Page;
import pt.psoft.g1.psoftg1.shared.services.SearchRequest;
import pt.psoft.g1.psoftg1.usermanagement.api.AuthenticatedAccount;

@Tag(name = "Lendings", description = "Endpoints for managing Lendings")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/lendings")
public class LendingController {
    private final LendingService lendingService;
    private final ReaderReplicaRepository readerReplicaRepository;
    private final ConcurrencyService concurrencyService;

    private final LendingViewMapper lendingViewMapper;

    @Operation(summary = "Creates a new Lending")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ResponseEntity<LendingView> create(
            @Valid @RequestBody final CreateLendingRequest resource) {

        final var lending = lendingService.create(resource);

        final var newlendingUri =
                ServletUriComponentsBuilder.fromCurrentRequestUri()
                        .pathSegment(lending.getLendingNumber())
                        .build()
                        .toUri();

        return ResponseEntity.created(newlendingUri)
                .contentType(MediaType.parseMediaType("application/hal+json"))
                .eTag(Long.toString(lending.getVersion()))
                .body(lendingViewMapper.toLendingView(lending));
    }

    @Operation(summary = "Gets a specific Lending")
    @GetMapping(value = "/{year}/{seq}")
    public ResponseEntity<LendingView> findByLendingNumber(
            Authentication authentication,
            @PathVariable("year") @Parameter(description = "The year of the Lending to find")
                    final Integer year,
            @PathVariable("seq") @Parameter(description = "The sequencial of the Lending to find")
                    final Integer seq) {

        final String ln = year + "/" + seq;
        final AuthenticatedAccount account = AuthenticatedAccount.from(authentication);
        final Lending lending =
                account.librarian()
                        ? existingLending(ln)
                        : ownedLending(
                                ln,
                                account,
                                "Reader does not have permission to view this lending");
        final var lendingUri = ServletUriComponentsBuilder.fromCurrentRequestUri().build().toUri();

        return ResponseEntity.ok()
                .location(lendingUri)
                .contentType(MediaType.parseMediaType("application/hal+json"))
                .eTag(Long.toString(lending.getVersion()))
                .body(lendingViewMapper.toLendingView(lending));
    }

    @Operation(summary = "Sets a lending as returned")
    @PatchMapping(value = "/{year}/{seq}")
    public ResponseEntity<LendingView> setLendingReturned(
            final WebRequest request,
            final Authentication authentication,
            @PathVariable("year")
                    @Parameter(description = "The year component of the Lending to find")
                    final Integer year,
            @PathVariable("seq")
                    @Parameter(description = "The sequential component of the Lending to find")
                    final Integer seq,
            @Valid @RequestBody final SetLendingReturnedRequest resource) {
        final long version = requiredVersion(request);
        final String ln = year + "/" + seq;
        ownedLending(
                ln,
                AuthenticatedAccount.from(authentication),
                "Reader does not have permission to edit this lending");
        final var lending = lendingService.setReturned(ln, resource, version);

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/hal+json"))
                .eTag(Long.toString(lending.getVersion()))
                .body(lendingViewMapper.toLendingView(lending));
    }

    @Operation(summary = "Renews a lending")
    @PatchMapping(value = "/{year}/{seq}/renew")
    public ResponseEntity<LendingView> renewLending(
            final WebRequest request,
            final Authentication authentication,
            @PathVariable("year")
                    @Parameter(description = "The year component of the Lending to renew")
                    final Integer year,
            @PathVariable("seq")
                    @Parameter(description = "The sequential component of the Lending to renew")
                    final Integer seq) {
        final long version = requiredVersion(request);
        final String ln = year + "/" + seq;
        ownedLending(
                ln,
                AuthenticatedAccount.from(authentication),
                "Reader does not have permission to renew this lending");
        final var lending = lendingService.renew(ln, version);

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/hal+json"))
                .eTag(Long.toString(lending.getVersion()))
                .body(lendingViewMapper.toLendingView(lending));
    }

    @Operation(summary = "Get average lendings duration")
    @GetMapping(value = "/avgDuration")
    public @ResponseBody ResponseEntity<LendingsAverageDurationView> getAvgDuration() {

        return ResponseEntity.ok()
                .body(
                        lendingViewMapper.toLendingsAverageDurationView(
                                lendingService.getAverageDuration()));
    }

    @Operation(summary = "Get list of overdue lendings")
    @GetMapping(value = "/overdue")
    public ListResponse<LendingView> getOverdueLendings(@Valid @RequestBody Page page) {
        final List<Lending> overdueLendings = lendingService.getOverdue(page);
        if (!overdueLendings.isEmpty()) {
            return new ListResponse<>(lendingViewMapper.toLendingView(overdueLendings));
        } else {
            throw new NotFoundException("No lendings to show");
        }
    }

    @PostMapping("/search")
    public ListResponse<LendingView> searchReaders(
            @RequestBody final SearchRequest<SearchLendingQuery> request) {
        final var readerList = lendingService.searchLendings(request.getPage(), request.getQuery());
        return new ListResponse<>(lendingViewMapper.toLendingView(readerList));
    }

    private long requiredVersion(WebRequest request) {
        final String ifMatchValue = request.getHeader(ConcurrencyService.IF_MATCH);
        if (ifMatchValue != null && !ifMatchValue.isEmpty() && !ifMatchValue.equals("null")) {
            return concurrencyService.getVersionFromIfMatchHeader(ifMatchValue);
        } else {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "You must issue a conditional PATCH using 'if-match'");
        }
    }

    private Lending existingLending(String lendingNumber) {
        return lendingService
                .findByLendingNumber(lendingNumber)
                .orElseThrow(() -> new NotFoundException(Lending.class, lendingNumber));
    }

    private Lending ownedLending(
            String lendingNumber, AuthenticatedAccount account, String denial) {
        final Lending lending = existingLending(lendingNumber);
        final ReaderReplica reader =
                readerReplicaRepository
                        .findByUserId(account.username())
                        .orElseThrow(
                                () ->
                                        new NotFoundException(
                                                ReaderReplica.class, account.username()));
        if (Objects.equals(reader.getReaderNumber(), lending.getReaderNumber())) {
            return lending;
        } else {
            throw new AccessDeniedException(denial);
        }
    }
}
