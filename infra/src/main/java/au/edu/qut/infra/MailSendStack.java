package au.edu.qut.infra;

import java.util.List;
import java.util.Map;

import software.amazon.awscdk.CfnOutput;
import software.amazon.awscdk.Duration;
import software.amazon.awscdk.RemovalPolicy;
import software.amazon.awscdk.Stack;
import software.amazon.awscdk.StackProps;
import software.amazon.awscdk.services.apigateway.LambdaRestApi;
import software.amazon.awscdk.services.iam.PolicyStatement;
import software.amazon.awscdk.services.lambda.Architecture;
import software.amazon.awscdk.services.lambda.Code;
import software.amazon.awscdk.services.lambda.Function;
import software.amazon.awscdk.services.lambda.Runtime;
import software.amazon.awscdk.services.logs.LogGroup;
import software.amazon.awscdk.services.logs.RetentionDays;
import software.constructs.Construct;

/**
 * Defines the infrastructure for the serverless mail-send API:
 * <ul>
 *   <li>a Lambda function running the Quarkus native executable on the {@code provided.al2023}
 *       custom runtime (packaged as {@code target/function.zip});</li>
 *   <li>an API Gateway REST API proxying all requests (including {@code POST /v1/send});</li>
 *   <li>least-privilege IAM permissions to send email via AWS SES.</li>
 * </ul>
 */
public class MailSendStack extends Stack {

    /** Path to the Quarkus native Lambda package, relative to the {@code infra/} directory. */
    private static final String FUNCTION_ZIP = "../target/function.zip";

    public MailSendStack(final Construct scope, final String id, final StackProps props) {
        super(scope, id, props);

        LogGroup logGroup = LogGroup.Builder.create(this, "MailSendFunctionLogs")
                .logGroupName("/aws/lambda/serverless-mail-send")
                .retention(RetentionDays.ONE_MONTH)
                .removalPolicy(RemovalPolicy.DESTROY)
                .build();

        Function function = Function.Builder.create(this, "MailSendFunction")
                .functionName("serverless-mail-send")
                .runtime(Runtime.PROVIDED_AL2023)
                // The handler value is ignored by the custom runtime but is required by CDK.
                .handler("not.used.in.provided.runtime")
                .code(Code.fromAsset(FUNCTION_ZIP))
                .architecture(Architecture.X86_64)
                .memorySize(256)
                .timeout(Duration.seconds(30))
                .logGroup(logGroup)
                .environment(Map.of(
                        "DISABLE_SIGNAL_HANDLERS", "true"))
                .build();

        // Allow sending email via SES. Scope to specific identities/regions in production.
        function.addToRolePolicy(PolicyStatement.Builder.create()
                .actions(List.of("ses:SendEmail", "ses:SendRawEmail"))
                .resources(List.of("*"))
                .build());

        LambdaRestApi api = LambdaRestApi.Builder.create(this, "MailSendApi")
                .restApiName("serverless-mail-send")
                .description("Proofpoint SER-compatible email submission API")
                .handler(function)
                .proxy(true)
                .build();

        CfnOutput.Builder.create(this, "ApiUrl")
                .description("Base URL of the email submission API (POST {url}v1/send)")
                .value(api.getUrl())
                .build();
    }
}
