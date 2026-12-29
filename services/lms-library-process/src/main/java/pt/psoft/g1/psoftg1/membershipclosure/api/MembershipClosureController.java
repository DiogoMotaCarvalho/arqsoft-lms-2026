package pt.psoft.g1.psoftg1.membershipclosure.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.security.RolesAllowed;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pt.psoft.g1.psoftg1.membershipclosure.services.MembershipClosureSaga;
import pt.psoft.g1.psoftg1.sagamanagement.api.OperationResponses;
import pt.psoft.g1.psoftg1.sagamanagement.api.OperationView;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaInstance;
import pt.psoft.g1.psoftg1.sagamanagement.services.SagaOutcomeAwaiter;
import pt.psoft.g1.psoftg1.usermanagement.model.Role;

@Tag(name = "Readers", description = "Reader processes")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/readers")
public class MembershipClosureController {

    private final MembershipClosureSaga closure;

    private final SagaOutcomeAwaiter awaiter;

    private final OperationResponses responses;

    @Operation(summary = "Closes the membership of a reader and disables the user account")
    @PostMapping("/{year}/{seq}/membership-closure")
    @RolesAllowed(Role.LIBRARIAN)
    public ResponseEntity<OperationView> close(
            @PathVariable("year") int year, @PathVariable("seq") int seq) {
        SagaInstance saga = closure.start(year + "/" + seq);
        return responses.outcome(awaiter.await(saga.getSagaId()));
    }
}
