package au.edu.qut.api.error;

import java.util.UUID;
import java.util.stream.Collectors;

import au.edu.qut.api.dto.ErrorResponse;
import jakarta.validation.ConstraintViolationException;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

/**
 * Maps bean-validation failures on the request body to an HTTP 400 with a Proofpoint
 * SER-style error response.
 */
@Provider
public class ValidationExceptionMapper implements ExceptionMapper<ConstraintViolationException> {

    @Override
    public Response toResponse(ConstraintViolationException exception) {
        String reason = exception.getConstraintViolations().stream()
                .map(v -> v.getPropertyPath() + " " + v.getMessage())
                .sorted()
                .collect(Collectors.joining("; "));
        if (reason.isBlank()) {
            reason = "bad request";
        }
        ErrorResponse body = new ErrorResponse(reason, UUID.randomUUID().toString());
        return Response.status(Response.Status.BAD_REQUEST)
                .entity(body)
                .build();
    }
}
