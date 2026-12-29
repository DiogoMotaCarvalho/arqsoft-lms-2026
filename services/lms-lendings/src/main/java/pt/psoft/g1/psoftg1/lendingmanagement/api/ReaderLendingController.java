package pt.psoft.g1.psoftg1.lendingmanagement.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pt.psoft.g1.psoftg1.exceptions.NotFoundException;
import pt.psoft.g1.psoftg1.lendingmanagement.model.Lending;
import pt.psoft.g1.psoftg1.lendingmanagement.model.replica.ReaderReplica;
import pt.psoft.g1.psoftg1.lendingmanagement.repositories.ReaderReplicaRepository;
import pt.psoft.g1.psoftg1.lendingmanagement.services.LendingService;
import pt.psoft.g1.psoftg1.usermanagement.api.AuthenticatedAccount;

@Tag(name = "Readers", description = "Lendings of a reader")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/readers")
public class ReaderLendingController {

    private final LendingService lendingService;

    private final ReaderReplicaRepository readerReplicaRepository;

    private final LendingViewMapper lendingViewMapper;

    @Operation(summary = "Gets the lendings of this reader by ISBN")
    @GetMapping(value = "/{year}/{seq}/lendings")
    public List<LendingView> getReaderLendings(
            Authentication authentication,
            @PathVariable("year") @Parameter(description = "The year of the Reader to find")
                    final Integer year,
            @PathVariable("seq") @Parameter(description = "The sequencial of the Reader to find")
                    final Integer seq,
            @RequestParam("isbn") @Parameter(description = "The ISBN of the Book to find")
                    final String isbn,
            @RequestParam(value = "returned", required = false)
                    @Parameter(description = "Filter by returned")
                    final Optional<Boolean> returned) {
        final String readerNumber = year + "/" + seq;
        final ReaderReplica reader =
                readerReplicaRepository
                        .findByReaderNumber(readerNumber)
                        .orElseThrow(() -> new NotFoundException(Lending.class, readerNumber));
        final AuthenticatedAccount account = AuthenticatedAccount.from(authentication);
        if (account.librarian() || reader.getUserId().equals(account.username())) {
            return nonEmpty(lendingService.listByReaderNumberAndIsbn(readerNumber, isbn, returned));
        } else {
            throw new AccessDeniedException(
                    "Reader does not have permission to view these lendings");
        }
    }

    private List<LendingView> nonEmpty(List<Lending> lendings) {
        if (!lendings.isEmpty()) {
            return lendingViewMapper.toLendingView(lendings);
        } else {
            throw new NotFoundException("No lendings found with provided ISBN");
        }
    }
}
