package au.edu.qut.api;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.notNullValue;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import org.junit.jupiter.api.Test;

@QuarkusTest
class SendResourceValidationTest {

    @Test
    void rejectsMissingRequiredFieldsWith400() {
        String body = """
                {
                  "from": { "email": "from@example.com" },
                  "headers": { "from": { "email": "from@example.com" } },
                  "content": [ { "body": "hi", "type": "text/plain" } ],
                  "tos": [ { "email": "to@example.com" } ],
                  "replyTos": []
                }
                """;
        given()
                .contentType(ContentType.JSON)
                .body(body)
                .when()
                .post("/v1/send")
                .then()
                .statusCode(400)
                .body("reason", notNullValue())
                .body("request_id", notNullValue());
    }

    @Test
    void rejectsInvalidEmailWith400() {
        String body = """
                {
                  "subject": "Subject",
                  "from": { "email": "not-an-email" },
                  "headers": { "from": { "email": "from@example.com" } },
                  "content": [ { "body": "hi", "type": "text/plain" } ],
                  "tos": [ { "email": "to@example.com" } ],
                  "replyTos": []
                }
                """;
        given()
                .contentType(ContentType.JSON)
                .body(body)
                .when()
                .post("/v1/send")
                .then()
                .statusCode(400)
                .body("request_id", notNullValue());
    }

    @Test
    void rejectsMalformedJsonWith400() {
        given()
                .contentType(ContentType.JSON)
                .body("{ not valid json ")
                .when()
                .post("/v1/send")
                .then()
                .statusCode(400)
                .body("request_id", notNullValue());
    }

    @Test
    void rejectsUnknownContentTypeValueWith400() {
        String body = """
                {
                  "subject": "Subject",
                  "from": { "email": "from@example.com" },
                  "headers": { "from": { "email": "from@example.com" } },
                  "content": [ { "body": "hi", "type": "application/json" } ],
                  "tos": [ { "email": "to@example.com" } ],
                  "replyTos": []
                }
                """;
        given()
                .contentType(ContentType.JSON)
                .body(body)
                .when()
                .post("/v1/send")
                .then()
                .statusCode(400)
                .body("request_id", notNullValue());
    }
}
