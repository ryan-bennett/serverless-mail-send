package au.edu.qut.api.mail;

import io.quarkus.runtime.annotations.RegisterForReflection;

/**
 * Registers the Jakarta Mail (Angus) content handlers for GraalVM native image. These
 * classes are looked up by name from {@code META-INF/mailcap} at runtime when serialising
 * MIME multipart messages, so they must be reachable via reflection. The matching resource
 * files are included via {@code quarkus.native.resources.includes} in application.properties.
 */
@RegisterForReflection(classNames = {
        "org.eclipse.angus.mail.util.MailStreamProvider",
        "org.eclipse.angus.mail.handlers.handler_base",
        "org.eclipse.angus.mail.handlers.multipart_mixed",
        "org.eclipse.angus.mail.handlers.text_plain",
        "org.eclipse.angus.mail.handlers.text_html",
        "org.eclipse.angus.mail.handlers.text_xml",
        "org.eclipse.angus.mail.handlers.message_rfc822"
})
public final class MailNativeConfiguration {

    private MailNativeConfiguration() {
    }
}
