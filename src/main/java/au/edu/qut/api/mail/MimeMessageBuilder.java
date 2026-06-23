package au.edu.qut.api.mail;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Properties;

import au.edu.qut.api.dto.Attachment;
import au.edu.qut.api.dto.Content;
import au.edu.qut.api.dto.Recipient;
import au.edu.qut.api.dto.SendRequest;
import jakarta.activation.CommandMap;
import jakarta.activation.DataHandler;
import jakarta.activation.MailcapCommandMap;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import jakarta.mail.util.ByteArrayDataSource;

/**
 * Builds a raw RFC&nbsp;5322 MIME message from a {@link SendRequest} so it can be sent
 * through AWS SES as raw content. This supports multipart alternative bodies, attachments,
 * inline parts, reply-to addresses, cc/bcc and a visible {@code From} header that may
 * differ from the envelope sender.
 */
@ApplicationScoped
public class MimeMessageBuilder {

    private static final Session SESSION = Session.getInstance(new Properties());

    static {
        registerContentHandlers();
    }

    /**
     * Registers the Jakarta Mail (Angus) content handlers on the default command map.
     *
     * <p>In a GraalVM native image (and some fat-jar setups) the {@code META-INF/mailcap}
     * resources that normally map MIME types to their {@code DataContentHandler}s are not
     * reliably discovered, which surfaces at send time as
     * {@code UnsupportedDataTypeException: no object DCH for MIME type multipart/*}. Adding
     * the handlers explicitly makes message serialisation deterministic regardless of how
     * resources are packaged. The handler classes are also registered for reflection in
     * {@link MailNativeConfiguration}.</p>
     */
    private static void registerContentHandlers() {
        MailcapCommandMap map = new MailcapCommandMap();
        map.addMailcap("text/plain;; x-java-content-handler=org.eclipse.angus.mail.handlers.text_plain");
        map.addMailcap("text/html;; x-java-content-handler=org.eclipse.angus.mail.handlers.text_html");
        map.addMailcap("text/xml;; x-java-content-handler=org.eclipse.angus.mail.handlers.text_xml");
        map.addMailcap("multipart/*;; x-java-content-handler=org.eclipse.angus.mail.handlers.multipart_mixed");
        map.addMailcap("message/rfc822;; x-java-content-handler=org.eclipse.angus.mail.handlers.message_rfc822");
        CommandMap.setDefaultCommandMap(map);
    }

    /**
     * Builds the MIME message and serialises it to bytes.
     */
    public byte[] build(SendRequest request) throws MessagingException {
        MimeMessage message = new MimeMessage(SESSION);

        try {
            // Visible From header comes from headers.from per the Proofpoint contract.
            message.setFrom(toAddress(request.headers().from()));
            message.setRecipients(Message.RecipientType.TO, toAddresses(request.tos()));
            message.setRecipients(Message.RecipientType.CC, toAddresses(request.cc()));
            message.setRecipients(Message.RecipientType.BCC, toAddresses(request.bcc()));

            InternetAddress[] replyTos = toAddresses(request.replyTos());
            if (replyTos.length > 0) {
                message.setReplyTo(replyTos);
            }

            message.setSubject(request.subject(), StandardCharsets.UTF_8.name());

            if (request.messageId() != null && !request.messageId().isBlank()) {
                message.setHeader("Message-ID", request.messageId());
            }

            MimeBodyPart body = buildBody(request.content());

            if (request.attachments() == null || request.attachments().isEmpty()) {
                message.setContent(body.getContent(), body.getContentType());
            } else {
                MimeMultipart mixed = new MimeMultipart("mixed");
                mixed.addBodyPart(body);
                for (Attachment attachment : request.attachments()) {
                    mixed.addBodyPart(buildAttachment(attachment));
                }
                message.setContent(mixed);
            }

            message.saveChanges();
            // saveChanges() rewrites Message-ID; restore the caller-supplied value.
            if (request.messageId() != null && !request.messageId().isBlank()) {
                message.setHeader("Message-ID", request.messageId());
            }

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            message.writeTo(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new MessagingException("Failed to serialise MIME message", e);
        }
    }

    private MimeBodyPart buildBody(List<Content> content) throws MessagingException {
        String plain = firstBody(content, "text/plain");
        String html = firstBody(content, "text/html");

        MimeBodyPart wrapper = new MimeBodyPart();
        if (plain != null && html != null) {
            MimeMultipart alternative = new MimeMultipart("alternative");
            alternative.addBodyPart(textPart(plain, "text/plain"));
            alternative.addBodyPart(textPart(html, "text/html"));
            wrapper.setContent(alternative);
        } else if (html != null) {
            wrapper.setContent(html, "text/html; charset=UTF-8");
        } else {
            wrapper.setContent(plain == null ? "" : plain, "text/plain; charset=UTF-8");
        }
        return wrapper;
    }

    private MimeBodyPart textPart(String value, String mimeType) throws MessagingException {
        MimeBodyPart part = new MimeBodyPart();
        part.setContent(value, mimeType + "; charset=UTF-8");
        return part;
    }

    private MimeBodyPart buildAttachment(Attachment attachment) throws MessagingException {
        MimeBodyPart part = new MimeBodyPart();
        byte[] bytes = Base64.getDecoder().decode(attachment.content());
        part.setDataHandler(new DataHandler(new ByteArrayDataSource(bytes, attachment.type())));

        if (attachment.filename() != null && !attachment.filename().isBlank()) {
            part.setFileName(attachment.filename());
        }
        if (Attachment.DISPOSITION_INLINE.equalsIgnoreCase(attachment.disposition())) {
            part.setDisposition("inline");
            if (attachment.id() != null && !attachment.id().isBlank()) {
                part.setContentID("<" + attachment.id() + ">");
            }
        } else {
            part.setDisposition("attachment");
        }
        return part;
    }

    private static String firstBody(List<Content> content, String type) {
        if (content == null) {
            return null;
        }
        return content.stream()
                .filter(c -> type.equalsIgnoreCase(c.type()))
                .map(Content::body)
                .findFirst()
                .orElse(null);
    }

    private static InternetAddress[] toAddresses(List<Recipient> recipients) throws MessagingException {
        if (recipients == null || recipients.isEmpty()) {
            return new InternetAddress[0];
        }
        InternetAddress[] addresses = new InternetAddress[recipients.size()];
        for (int i = 0; i < recipients.size(); i++) {
            addresses[i] = toAddress(recipients.get(i));
        }
        return addresses;
    }

    private static InternetAddress toAddress(Recipient recipient) throws MessagingException {
        try {
            return new InternetAddress(recipient.email(), recipient.name(), StandardCharsets.UTF_8.name());
        } catch (UnsupportedEncodingException e) {
            throw new MessagingException("Invalid recipient encoding", e);
        }
    }
}
