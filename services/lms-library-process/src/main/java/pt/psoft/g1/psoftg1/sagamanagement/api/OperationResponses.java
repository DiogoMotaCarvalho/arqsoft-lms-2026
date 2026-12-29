package pt.psoft.g1.psoftg1.sagamanagement.api;

import java.net.URI;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaInstance;
import pt.psoft.g1.psoftg1.sagamanagement.services.SagaDataMapper;

@Component
@RequiredArgsConstructor
public class OperationResponses {

    public static final String OPERATIONS_PATH = "/api/v1/operations/";

    private final SagaDataMapper dataMapper;

    public ResponseEntity<OperationView> outcome(SagaInstance saga) {
        OperationView view = view(saga);
        return switch (saga.getStatus()) {
            case COMPLETED -> ResponseEntity.ok(view);
            case COMPENSATED -> ResponseEntity.status(HttpStatus.CONFLICT).body(view);
            default ->
                    ResponseEntity.accepted()
                            .location(URI.create(OPERATIONS_PATH + saga.getSagaId()))
                            .body(view);
        };
    }

    public OperationView view(SagaInstance saga) {
        return new OperationView(
                saga.getSagaId(),
                saga.getType(),
                saga.getStatus().name(),
                saga.getCurrentStep(),
                dataMapper.tree(saga),
                saga.getFailureReason());
    }
}
