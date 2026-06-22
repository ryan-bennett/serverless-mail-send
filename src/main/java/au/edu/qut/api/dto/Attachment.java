package au.edu.qut.api.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.quarkus.runtime.annotations.RegisterForReflection;
import jakarta.validation.constraints.NotBlank;

/**
 * An attachment as defined by the Proofpoint SER send contract. {@code content} is
 * base64-encoded. {@code disposition} is {@code attachment} or {@code inline}; inline
 * parts reference {@code id} as the MIME Content-ID.
 */
@RegisterForReflection
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Attachment(
        @NotBlank String content,
        @NotBlank String disposition,
        @NotBlank String type,
        String filename,
        String id) {

    public static final String DISPOSITION_INLINE = "inline";
    public static final String DISPOSITION_ATTACHMENT = "attachment";
}
