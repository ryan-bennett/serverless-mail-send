package au.edu.qut.infra;

import software.amazon.awscdk.App;
import software.amazon.awscdk.Environment;
import software.amazon.awscdk.StackProps;

/**
 * CDK application entry point. Synthesises the {@link MailSendStack}, which deploys the
 * Quarkus native Lambda behind API Gateway with permission to send via AWS SES.
 */
public final class InfraApp {

    private InfraApp() {
    }

    public static void main(final String[] args) {
        App app = new App();

        new MailSendStack(app, "ServerlessMailSendStack", StackProps.builder()
                .env(Environment.builder()
                        .account(System.getenv("CDK_DEFAULT_ACCOUNT"))
                        .region(System.getenv("CDK_DEFAULT_REGION"))
                        .build())
                .description("Proofpoint-compatible email send API backed by AWS SES")
                .build());

        app.synth();
    }
}
