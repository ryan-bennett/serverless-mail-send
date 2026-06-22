package au.edu.qut.api.mail;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Properties;

import au.edu.qut.api.dto.Attachment;
import au.edu.qut.api.dto.Content;
import au.edu.qut.api.dto.Headers;
import au.edu.qut.api.dto.Recipient;
import au.edu.qut.api.dto.SendRequest;
import jakarta.mail.Message;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import org.junit.jupiter.api.Test;

class MimeMessageBuilderTest {

    private final MimeMessageBuilder builder = new MimeMessageBuilder();

    private MimeMessage parse(byte[] bytes) throws Exception {
        Session session = Session.getInstance(new Properties());
        return new MimeMessage(session, new ByteArrayInputStream(bytes));
    }

    @Test
    void buildsHeadersSubjectAndRecipients() throws Exception {
        SendRequest request = new SendRequest(
                null,
                "Hello there",
                new Recipient("envelope@example.com", "Envelope Sender"),
                new Headers(new Recipient("visible@example.com", "Visible From")),
                List.of(new Content("Plain body", "text/plain")),
                List.of(new Recipient("to@example.com", "To Person")),
                List.of(new Recipient("reply@example.com", null)),
                List.of(new Recipient("cc@example.com", null)),
                List.of(new Recipient("bcc@example.com", null)),
                null);

        MimeMessage message = parse(builder.build(request));

        assertEquals("Hello there", message.getSubject());
        assertEquals("visible@example.com",
                ((InternetAddress) message.getFrom()[0]).getAddress());
        assertEquals("to@example.com",
                ((InternetAddress) message.getRecipients(Message.RecipientType.TO)[0]).getAddress());
        assertEquals("cc@example.com",
                ((InternetAddress) message.getRecipients(Message.RecipientType.CC)[0]).getAddress());
        assertEquals("bcc@example.com",
                ((InternetAddress) message.getRecipients(Message.RecipientType.BCC)[0]).getAddress());
        assertEquals("reply@example.com",
                ((InternetAddress) message.getReplyTo()[0]).getAddress());
    }

    @Test
    void buildsMultipartAlternativeForPlainAndHtml() throws Exception {
        SendRequest request = new SendRequest(
                null,
                "Subject",
                new Recipient("from@example.com", null),
                new Headers(new Recipient("from@example.com", null)),
                List.of(new Content("Plain body", "text/plain"),
                        new Content("<p>HTML body</p>", "text/html")),
                List.of(new Recipient("to@example.com", null)),
                List.of(),
                null,
                null,
                null);

        MimeMessage message = parse(builder.build(request));

        assertTrue(message.getContentType().toLowerCase().contains("multipart/alternative"),
                "expected multipart/alternative, got " + message.getContentType());
        MimeMultipart multipart = (MimeMultipart) message.getContent();
        assertEquals(2, multipart.getCount());
    }

    @Test
    void buildsMixedMultipartWithAttachment() throws Exception {
        byte[] data = "attachment-bytes".getBytes(StandardCharsets.UTF_8);
        SendRequest request = new SendRequest(
                null,
                "With attachment",
                new Recipient("from@example.com", null),
                new Headers(new Recipient("from@example.com", null)),
                List.of(new Content("<p>hi</p>", "text/html")),
                List.of(new Recipient("to@example.com", null)),
                List.of(),
                null,
                null,
                List.of(new Attachment(
                        Base64.getEncoder().encodeToString(data),
                        Attachment.DISPOSITION_ATTACHMENT,
                        "text/plain",
                        "note.txt",
                        null)));

        MimeMessage message = parse(builder.build(request));

        assertTrue(message.getContentType().toLowerCase().contains("multipart/mixed"),
                "expected multipart/mixed, got " + message.getContentType());
        MimeMultipart multipart = (MimeMultipart) message.getContent();
        assertEquals(2, multipart.getCount());
        assertEquals("note.txt", multipart.getBodyPart(1).getFileName());
        assertArrayEquals(data, multipart.getBodyPart(1).getInputStream().readAllBytes());
    }

    @Test
    void preservesSuppliedMessageId() throws Exception {
        SendRequest request = new SendRequest(
                "<custom-id@example.com>",
                "Subject",
                new Recipient("from@example.com", null),
                new Headers(new Recipient("from@example.com", null)),
                List.of(new Content("body", "text/plain")),
                List.of(new Recipient("to@example.com", null)),
                List.of(),
                null,
                null,
                null);

        MimeMessage message = parse(builder.build(request));

        assertEquals("<custom-id@example.com>", message.getMessageID());
    }
}
