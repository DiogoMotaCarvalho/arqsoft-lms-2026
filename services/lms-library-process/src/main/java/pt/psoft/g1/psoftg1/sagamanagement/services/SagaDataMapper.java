package pt.psoft.g1.psoftg1.sagamanagement.services;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import pt.psoft.g1.psoftg1.sagamanagement.model.SagaInstance;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
public class SagaDataMapper {

    private final ObjectMapper objectMapper;

    public String toJson(Object data) {
        return objectMapper.writeValueAsString(data);
    }

    public <T> T read(SagaInstance saga, Class<T> type) {
        return objectMapper.readValue(saga.getPayload(), type);
    }

    public void write(SagaInstance saga, Object data) {
        saga.recordData(toJson(data));
    }

    public JsonNode tree(SagaInstance saga) {
        return objectMapper.readTree(saga.getPayload());
    }
}
