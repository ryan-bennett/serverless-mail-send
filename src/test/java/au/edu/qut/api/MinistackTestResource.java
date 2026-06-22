package au.edu.qut.api;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;

/**
 * Starts a ministack (open-source AWS emulator) container and points the SES client at it
 * for integration tests, so emails are captured locally instead of being sent.
 */
public class MinistackTestResource implements QuarkusTestResourceLifecycleManager {

    private static final int GATEWAY_PORT = 4566;
    private static final DockerImageName IMAGE = DockerImageName.parse("ministackorg/ministack:latest");

    private GenericContainer<?> container;

    @Override
    public Map<String, String> start() {
        container = new GenericContainer<>(IMAGE)
                .withExposedPorts(GATEWAY_PORT)
                .waitingFor(Wait.forHttp("/_ministack/health")
                        .forPort(GATEWAY_PORT)
                        .forStatusCode(200)
                        .withStartupTimeout(Duration.ofSeconds(120)));
        container.start();

        String endpoint = "http://" + container.getHost() + ":" + container.getMappedPort(GATEWAY_PORT);

        Map<String, String> config = new HashMap<>();
        config.put("quarkus.ses.endpoint-override", endpoint);
        config.put("quarkus.ses.aws.region", "us-east-1");
        config.put("quarkus.ses.aws.credentials.type", "static");
        config.put("quarkus.ses.aws.credentials.static-provider.access-key-id", "test");
        config.put("quarkus.ses.aws.credentials.static-provider.secret-access-key", "test");
        config.put("ministack.endpoint", endpoint);
        return config;
    }

    @Override
    public void stop() {
        if (container != null) {
            container.stop();
        }
    }
}
