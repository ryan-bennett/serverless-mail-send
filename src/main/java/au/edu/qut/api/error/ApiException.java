package au.edu.qut.api.error;

import jakarta.ws.rs.core.Response;

/**
 * An application error that maps to a Proofpoint SER-style error response
 * ({@code { "reason": ..., "request_id": ... }}) with a specific HTTP status code.
 */
public class ApiException extends RuntimeException {

    private final int status;
    private final String reason;

    public ApiException(int status, String reason) {
        super(reason);
        this.status = status;
        this.reason = reason;
    }

    public int status() {
        return status;
    }

    public String reason() {
        return reason;
    }

    public static ApiException badRequest(String reason) {
        return new ApiException(Response.Status.BAD_REQUEST.getStatusCode(), reason);
    }

    public static ApiException payloadTooLarge(String reason) {
        return new ApiException(413, reason);
    }

    public static ApiException tooManyRequests(String reason) {
        return new ApiException(429, reason);
    }

    public static ApiException internalError(String reason) {
        return new ApiException(Response.Status.INTERNAL_SERVER_ERROR.getStatusCode(), reason);
    }
}
