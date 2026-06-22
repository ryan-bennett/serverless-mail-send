package au.edu.qut.api.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.quarkus.runtime.annotations.RegisterForReflection;

/**
 * Success response for {@code POST /v1/send}. Field names are snake_case to match the
 * Proofpoint SER contract.
 */
@RegisterForReflection
public record SendResponse(
        @JsonProperty("message_id") String messageId,
        @JsonProperty("reason") String reason,
        @JsonProperty("request_id") String requestId) {

    public static SendResponse accepted(String messageId, String requestId) {
        return new SendResponse(messageId, "accepted", requestId);
    }
}
