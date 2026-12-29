package pt.psoft.g1.psoftg1.sagamanagement.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pt.psoft.g1.psoftg1.sagamanagement.repositories.SagaInstanceRepository;

@Tag(name = "Operations", description = "State of long-running process operations (sagas)")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/operations")
public class OperationController {

    private final SagaInstanceRepository sagaRepository;

    private final OperationResponses responses;

    @Operation(summary = "Gets the state of an operation")
    @GetMapping("/{id}")
    public ResponseEntity<OperationView> findById(@PathVariable("id") String operationId) {
        return sagaRepository
                .findBySagaId(operationId)
                .map(saga -> ResponseEntity.ok(responses.view(saga)))
                .orElse(ResponseEntity.notFound().build());
    }
}
