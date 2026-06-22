package au.edu.qut.api.error;

import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.ext.Provider;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/**
 * Rejects request bodies larger than {@code mail.max-message-bytes} with HTTP 413,
 * matching the Proofpoint SER "request entity too large" behaviour.
 */
@Provider
public class PayloadSizeFilter implements ContainerRequestFilter {

    @ConfigProperty(name = "mail.max-message-bytes")
    long maxMessageBytes;

    @Override
    public void filter(ContainerRequestContext requestContext) {
        String contentLength = requestContext.getHeaderString(HttpHeaders.CONTENT_LENGTH);
        if (contentLength == null || contentLength.isBlank()) {
            return;
        }
        try {
            long length = Long.parseLong(contentLength.trim());
            if (length > maxMessageBytes) {
                throw ApiException.payloadTooLarge("request entity too large");
            }
        } catch (NumberFormatException e) {
            // Ignore an unparseable Content-Length; downstream handling will deal with it.
        }
    }
}
