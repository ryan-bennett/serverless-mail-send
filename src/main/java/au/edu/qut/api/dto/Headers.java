package au.edu.qut.api.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.quarkus.runtime.annotations.RegisterForReflection;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/**
 * Message headers. The Proofpoint SER contract carries the visible {@code From} header
 * here, which may differ from the envelope {@code from}.
 */
@RegisterForReflection
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Headers(
        @NotNull @Valid Recipient from) {
}
