package pt.psoft.g1.psoftg1.genreconsolidation.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.security.RolesAllowed;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import pt.psoft.g1.psoftg1.genreconsolidation.services.GenreConsolidationSaga;
import pt.psoft.g1.psoftg1.sagamanagement.api.OperationResponses;
import pt.psoft.g1.psoftg1.sagamanagement.api.OperationView;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaInstance;
import pt.psoft.g1.psoftg1.sagamanagement.services.SagaOutcomeAwaiter;
import pt.psoft.g1.psoftg1.usermanagement.model.Role;

@Tag(name = "Genres", description = "Genre processes")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/genres")
public class GenreConsolidationController {

    private final GenreConsolidationSaga consolidation;

    private final SagaOutcomeAwaiter awaiter;

    private final OperationResponses responses;

    @Operation(summary = "Consolidates a genre into another existing genre")
    @PostMapping("/{id}/consolidation")
    @RolesAllowed(Role.LIBRARIAN)
    public ResponseEntity<OperationView> consolidate(
            @PathVariable("id") String sourceGenreId,
            @Valid @RequestBody ConsolidateGenreRequest request) {
        if (!sourceGenreId.equals(request.targetGenreId())) {
            SagaInstance saga = consolidation.start(sourceGenreId, request.targetGenreId());
            return responses.outcome(awaiter.await(saga.getSagaId()));
        } else {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "A genre cannot be consolidated into itself");
        }
    }
}
