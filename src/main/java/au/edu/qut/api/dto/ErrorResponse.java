package au.edu.qut.api.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.quarkus.runtime.annotations.RegisterForReflection;

/**
 * Error response body, Proofpoint SER style: {@code { "reason": ..., "request_id": ... }}.
 */
@RegisterForReflection
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ErrorResponse(
        @JsonProperty("reason") String reason,
        @JsonProperty("request_id") String requestId) {
}
