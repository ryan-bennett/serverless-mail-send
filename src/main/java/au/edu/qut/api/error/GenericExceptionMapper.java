package au.edu.qut.api.error;

import java.util.UUID;

import au.edu.qut.api.dto.ErrorResponse;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;
import org.jboss.logging.Logger;

/**
 * Catch-all mapper that renders any otherwise-unhandled exception as a Proofpoint
 * SER-style error response. {@link WebApplicationException} statuses (e.g. 400 for an
 * unparseable body, 404, 405) are preserved; everything else becomes a 500.
 */
@Provider
public class GenericExceptionMapper implements ExceptionMapper<Throwable> {

    private static final Logger LOG = Logger.getLogger(GenericExceptionMapper.class);

    @Override
    public Response toResponse(Throwable exception) {
        int status = Response.Status.INTERNAL_SERVER_ERROR.getStatusCode();
        String reason = "internal server error";

        if (exception instanceof WebApplicationException wae) {
            status = wae.getResponse().getStatus();
            reason = defaultReasonFor(status);
        } else {
            LOG.error("Unhandled error while processing request", exception);
        }

        ErrorResponse body = new ErrorResponse(reason, UUID.randomUUID().toString());
        return Response.status(status).entity(body).build();
    }

    private static String defaultReasonFor(int status) {
        return switch (status) {
            case 400 -> "bad request";
            case 401 -> "unauthorized";
            case 403 -> "forbidden";
            case 404 -> "not found";
            case 405 -> "method not allowed";
            case 413 -> "request entity too large";
            case 415 -> "unsupported media type";
            case 429 -> "too many requests";
            default -> "internal server error";
        };
    }
}
