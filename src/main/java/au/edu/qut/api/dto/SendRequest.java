package au.edu.qut.api.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.quarkus.runtime.annotations.RegisterForReflection;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

/**
 * Request body for {@code POST /v1/send}, compatible with the Proofpoint Secure Email
 * Relay email-submission "send" operation.
 *
 * @see <a href="https://api-docs.ser.proofpoint.com/docs/email-submission/operations/send">SER send</a>
 */
@RegisterForReflection
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SendRequest(
        String messageId,
        @NotBlank String subject,
        @NotNull @Valid Recipient from,
        @NotNull @Valid Headers headers,
        @NotEmpty List<@Valid @NotNull Content> content,
        @NotEmpty List<@Valid @NotNull Recipient> tos,
        @NotNull List<@Valid @NotNull Recipient> replyTos,
        List<@Valid @NotNull Recipient> cc,
        List<@Valid @NotNull Recipient> bcc,
        List<@Valid @NotNull Attachment> attachments) {
}
