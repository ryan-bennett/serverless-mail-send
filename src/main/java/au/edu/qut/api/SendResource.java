package au.edu.qut.api;

import java.util.UUID;

import au.edu.qut.api.dto.SendRequest;
import au.edu.qut.api.dto.SendResponse;
import au.edu.qut.api.error.ApiException;
import au.edu.qut.api.mail.SesEmailSender;
import jakarta.inject.Inject;
import jakarta.mail.MessagingException;
import jakarta.validation.Valid;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import org.jboss.logging.Logger;

/**
 * REST endpoint compatible with the Proofpoint Secure Email Relay email-submission
 * "send" operation. Accepts a {@link SendRequest} and delivers it through AWS SES.
 */
@Path("/v1/send")
public class SendResource {

    private static final Logger LOG = Logger.getLogger(SendResource.class);

    private final SesEmailSender emailSender;

    @Inject
    public SendResource(SesEmailSender emailSender) {
        this.emailSender = emailSender;
    }

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public SendResponse send(@Valid SendRequest request) {
        String requestId = UUID.randomUUID().toString();
        try {
            String messageId = emailSender.send(request);
            return SendResponse.accepted(messageId, requestId);
        } catch (MessagingException e) {
            LOG.errorf(e, "Failed to build MIME message (request_id=%s)", requestId);
            throw ApiException.badRequest("unable to build message: " + e.getMessage());
        } catch (RuntimeException e) {
            LOG.errorf(e, "Failed to send message via SES (request_id=%s)", requestId);
            throw ApiException.internalError("failed to send message");
        }
    }
}
