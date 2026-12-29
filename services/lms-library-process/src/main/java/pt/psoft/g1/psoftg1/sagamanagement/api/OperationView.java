package pt.psoft.g1.psoftg1.sagamanagement.api;

import tools.jackson.databind.JsonNode;

public record OperationView(
        String operationId,
        String type,
        String status,
        String step,
        JsonNode result,
        String failureReason) {}
