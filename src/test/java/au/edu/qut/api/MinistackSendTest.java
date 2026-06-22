package au.edu.qut.api;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.notNullValue;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * End-to-end test: POST a Proofpoint-compatible request to {@code /v1/send}, which sends
 * the email through AWS SES emulated by ministack, then verify the captured message via
 * ministack's inspection endpoint.
 */
@QuarkusTest
@QuarkusTestResource(MinistackTestResource.class)
class MinistackSendTest {

    @ConfigProperty(name = "ministack.endpoint")
    String ministackEndpoint;

    @BeforeEach
    void resetMinistack() {
        given().baseUri(ministackEndpoint)
                .when().post("/_ministack/reset")
                .then().statusCode(200);
    }

    @Test
    void sendsEmailThroughSesAndCapturesIt() {
        String subject = "Integration subject " + UUID.randomUUID();
        String body = """
                {
                  "subject": "%s",
                  "from": { "email": "sender@example.com", "name": "Sender" },
                  "headers": { "from": { "email": "noreply@example.com", "name": "No Reply" } },
                  "content": [
                    { "body": "Plain text body", "type": "text/plain" },
                    { "body": "<p>HTML body</p>", "type": "text/html" }
                  ],
                  "tos": [ { "email": "recipient@example.com", "name": "Recipient" } ],
                  "cc": [ { "email": "cc@example.com" } ],
                  "replyTos": [ { "email": "reply@example.com" } ]
                }
                """.formatted(subject);

        given()
                .contentType(ContentType.JSON)
                .body(body)
                .when()
                .post("/v1/send")
                .then()
                .statusCode(200)
                .body("message_id", notNullValue())
                .body("reason", equalTo("accepted"))
                .body("request_id", notNullValue());

        Response messages = given().baseUri(ministackEndpoint)
                .when().get("/_ministack/ses/messages")
                .then().statusCode(200)
                .extract().response();

        String payload = messages.asString();
        assertTrue(payload.contains(subject), "captured SES messages should contain the subject: " + payload);
        assertTrue(payload.contains("recipient@example.com"),
                "captured SES messages should contain the recipient: " + payload);
        assertTrue(payload.contains("sender@example.com"),
                "captured SES messages should record the envelope source: " + payload);
    }

    @Test
    void sendWithAttachmentSucceeds() {
        String subject = "Attachment subject " + UUID.randomUUID();
        String attachmentContent = java.util.Base64.getEncoder()
                .encodeToString("hello attachment".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        String body = """
                {
                  "subject": "%s",
                  "from": { "email": "sender@example.com" },
                  "headers": { "from": { "email": "sender@example.com" } },
                  "content": [ { "body": "<p>see attachment</p>", "type": "text/html" } ],
                  "tos": [ { "email": "recipient@example.com" } ],
                  "replyTos": [],
                  "attachments": [
                    { "content": "%s", "disposition": "attachment", "type": "text/plain", "filename": "note.txt" }
                  ]
                }
                """.formatted(subject, attachmentContent);

        given()
                .contentType(ContentType.JSON)
                .body(body)
                .when()
                .post("/v1/send")
                .then()
                .statusCode(200)
                .body("reason", equalTo("accepted"));

        Response messages = given().baseUri(ministackEndpoint)
                .when().get("/_ministack/ses/messages")
                .then().statusCode(200)
                .extract().response();

        assertTrue(messages.asString().contains(subject),
                "captured SES messages should contain the subject");
    }

    static {
        // ministack inspection calls use an absolute baseUri; keep relative app calls intact.
        RestAssured.enableLoggingOfRequestAndResponseIfValidationFails();
    }
}
