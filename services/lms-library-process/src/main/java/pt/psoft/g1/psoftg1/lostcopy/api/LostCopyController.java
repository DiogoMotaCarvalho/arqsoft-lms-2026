package pt.psoft.g1.psoftg1.lostcopy.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.security.RolesAllowed;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pt.psoft.g1.psoftg1.lostcopy.services.LostCopySaga;
import pt.psoft.g1.psoftg1.sagamanagement.api.OperationResponses;
import pt.psoft.g1.psoftg1.sagamanagement.api.OperationView;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaInstance;
import pt.psoft.g1.psoftg1.sagamanagement.services.SagaOutcomeAwaiter;
import pt.psoft.g1.psoftg1.usermanagement.model.Role;

@Tag(name = "Lendings", description = "Lending processes")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/lendings")
public class LostCopyController {

    private final LostCopySaga lostCopy;

    private final SagaOutcomeAwaiter awaiter;

    private final OperationResponses responses;

    @Operation(summary = "Reports the loss of the copy of an active lending")
    @PostMapping("/{year}/{seq}/loss")
    @RolesAllowed(Role.LIBRARIAN)
    public ResponseEntity<OperationView> reportLoss(
            @PathVariable("year") Integer year, @PathVariable("seq") Integer seq) {
        SagaInstance saga = lostCopy.start(year + "/" + seq);
        return responses.outcome(awaiter.await(saga.getSagaId()));
    }
}
