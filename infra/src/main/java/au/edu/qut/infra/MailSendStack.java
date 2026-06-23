package au.edu.qut.infra;

import java.util.HashMap;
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
                .architecture(resolveArchitecture())
                .memorySize(256)
                .timeout(Duration.seconds(30))
                .logGroup(logGroup)
                .environment(buildEnvironment())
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
                // Treat all media types as binary so API Gateway base64-decodes the binary
                // responses that Quarkus marks with isBase64Encoded=true (e.g. the Swagger UI
                // logo.png / favicon). Quarkus still returns text responses (JSON, JS, CSS,
                // the OpenAPI document) without base64, which API Gateway passes through.
                .binaryMediaTypes(List.of("*/*"))
                .build();

        CfnOutput.Builder.create(this, "ApiUrl")
                .description("Base URL of the email submission API (POST {url}v1/send)")
                .value(api.getUrl())
                .build();
    }

    /**
     * Builds the Lambda environment. The default/production path only sets
     * {@code DISABLE_SIGNAL_HANDLERS}. When integration context parameters are supplied
     * (e.g. when deploying to ministack), additional env vars are injected to point the
     * application's SES client at the local emulator.
     *
     * <p>Supported context keys (all optional):</p>
     * <ul>
     *   <li>{@code sesEndpointOverride} -> {@code SES_ENDPOINT_OVERRIDE}</li>
     *   <li>{@code sesCredentialsType} -> {@code SES_CREDENTIALS_TYPE} (e.g. {@code static})</li>
     * </ul>
     *
     * <p>Note: {@code AWS_REGION} and the AWS credential variables
     * ({@code AWS_ACCESS_KEY_ID}, {@code AWS_SECRET_ACCESS_KEY}) are reserved by the Lambda
     * runtime and are injected automatically (by real AWS or by ministack), so they are
     * intentionally not set here.</p>
     */
    private Map<String, String> buildEnvironment() {
        Map<String, String> env = new HashMap<>();
        env.put("DISABLE_SIGNAL_HANDLERS", "true");

        putIfPresent(env, "SES_ENDPOINT_OVERRIDE", "sesEndpointOverride");
        putIfPresent(env, "SES_CREDENTIALS_TYPE", "sesCredentialsType");

        return env;
    }

    private void putIfPresent(final Map<String, String> env, final String envName, final String contextKey) {
        String value = stringContext(contextKey);
        if (value != null && !value.isBlank()) {
            env.put(envName, value);
        }
    }

    /**
     * Resolves the Lambda architecture from the optional {@code lambdaArchitecture} context
     * key ({@code arm64} or {@code x86_64}). Defaults to {@code x86_64} to match the native
     * build target.
     */
    private Architecture resolveArchitecture() {
        String arch = stringContext("lambdaArchitecture");
        if (arch != null && arch.equalsIgnoreCase("arm64")) {
            return Architecture.ARM_64;
        }
        return Architecture.X86_64;
    }

    private String stringContext(final String key) {
        Object value = this.getNode().tryGetContext(key);
        return value == null ? null : value.toString();
    }
}
