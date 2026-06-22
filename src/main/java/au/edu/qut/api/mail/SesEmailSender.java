package au.edu.qut.api.mail;

import java.util.ArrayList;
import java.util.List;

import au.edu.qut.api.dto.Recipient;
import au.edu.qut.api.dto.SendRequest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.mail.MessagingException;
import software.amazon.awssdk.core.SdkBytes;
import software.amazon.awssdk.services.ses.SesClient;
import software.amazon.awssdk.services.ses.model.RawMessage;
import software.amazon.awssdk.services.ses.model.SendRawEmailRequest;
import software.amazon.awssdk.services.ses.model.SendRawEmailResponse;

/**
 * Sends an email built from a {@link SendRequest} through AWS SES using the raw-message
 * API, which preserves attachments, custom headers, cc/bcc and reply-to addresses.
 */
@ApplicationScoped
public class SesEmailSender {

    private final MimeMessageBuilder mimeMessageBuilder;
    private final SesClient sesClient;

    @Inject
    public SesEmailSender(MimeMessageBuilder mimeMessageBuilder, SesClient sesClient) {
        this.mimeMessageBuilder = mimeMessageBuilder;
        this.sesClient = sesClient;
    }

    /**
     * Builds and sends the message, returning the SES message id.
     *
     * @throws MessagingException if the MIME message cannot be built
     */
    public String send(SendRequest request) throws MessagingException {
        byte[] mime = mimeMessageBuilder.build(request);

        SendRawEmailRequest sesRequest = SendRawEmailRequest.builder()
                .source(request.from().email())
                .destinations(allDestinations(request))
                .rawMessage(RawMessage.builder()
                        .data(SdkBytes.fromByteArray(mime))
                        .build())
                .build();

        SendRawEmailResponse response = sesClient.sendRawEmail(sesRequest);
        return response.messageId();
    }

    private static List<String> allDestinations(SendRequest request) {
        List<String> destinations = new ArrayList<>();
        addEmails(destinations, request.tos());
        addEmails(destinations, request.cc());
        addEmails(destinations, request.bcc());
        return destinations;
    }

    private static void addEmails(List<String> target, List<Recipient> recipients) {
        if (recipients != null) {
            recipients.forEach(r -> target.add(r.email()));
        }
    }
}
