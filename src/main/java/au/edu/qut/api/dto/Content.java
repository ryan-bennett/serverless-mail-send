package au.edu.qut.api.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.quarkus.runtime.annotations.RegisterForReflection;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * A body part of the message. Mirrors the Proofpoint SER {@code content[]} entries.
 */
@RegisterForReflection
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Content(
        @NotNull String body,
        @NotNull @Pattern(regexp = "text/html|text/plain") String type) {
}
