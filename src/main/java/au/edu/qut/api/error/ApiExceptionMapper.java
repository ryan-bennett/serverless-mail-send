package au.edu.qut.api.error;

import java.util.UUID;

import au.edu.qut.api.dto.ErrorResponse;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

/**
 * Maps {@link ApiException} to a Proofpoint SER-style error response.
 */
@Provider
public class ApiExceptionMapper implements ExceptionMapper<ApiException> {

    @Override
    public Response toResponse(ApiException exception) {
        ErrorResponse body = new ErrorResponse(exception.reason(), UUID.randomUUID().toString());
        return Response.status(exception.status())
                .entity(body)
                .build();
    }
}
