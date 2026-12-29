package pt.psoft.g1.psoftg1.sagamanagement.api;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaInstance;
import pt.psoft.g1.psoftg1.sagamanagement.services.SagaDataMapper;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class OperationResponsesTest {

    @Spy private SagaDataMapper dataMapper = new SagaDataMapper(JsonMapper.builder().build());

    @InjectMocks private OperationResponses responses;

    private final SagaInstance saga =
            SagaInstance.start("GenreConsolidation", "ConsolidateGenre", "{\"booksMoved\":2}");

    @Test
    void ensureCompletedSagaAnswersOkWithItsResult() {
        saga.complete();

        ResponseEntity<OperationView> response = responses.outcome(saga);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().status()).isEqualTo("COMPLETED");
        assertThat(response.getBody().result().get("booksMoved").asInt()).isEqualTo(2);
    }

    @Test
    void ensureCompensatedSagaAnswersConflictWithTheReason() {
        saga.compensate("unknown genre");
        saga.markCompensated();

        ResponseEntity<OperationView> response = responses.outcome(saga);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody().failureReason()).isEqualTo("unknown genre");
    }

    @Test
    void ensureRunningSagaAnswersAcceptedWithTheOperationLocation() {
        ResponseEntity<OperationView> response = responses.outcome(saga);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(response.getHeaders().getLocation())
                .hasToString("/api/v1/operations/" + saga.getSagaId());
        assertThat(response.getBody().step()).isEqualTo("ConsolidateGenre");
    }

    @Test
    void ensureCompensatingSagaAnswersAccepted() {
        saga.compensate("readers unavailable");

        assertThat(responses.outcome(saga).getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
    }
}
