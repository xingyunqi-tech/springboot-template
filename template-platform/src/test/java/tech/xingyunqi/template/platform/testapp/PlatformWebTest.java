package tech.xingyunqi.template.platform.testapp;

import org.junit.jupiter.api.parallel.ResourceLock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@ResourceLock(PlatformTestApplication.SPRING_BOOT_LOGGING)
@SpringBootTest(classes = PlatformTestApplication.class)
@AutoConfigureMockMvc
public abstract class PlatformWebTest {

    public static final String METRICS_TOKEN = "metrics-token-for-tests";

    @Autowired
    protected MockMvcTester mvc;

    @DynamicPropertySource
    static void platformProperties(DynamicPropertyRegistry registry) {
        registry.add("app.service-name", () -> "platform-test");
        registry.add("app.auth.issuer", () -> TestTokens.ISSUER);
        registry.add("app.auth.audience", () -> TestTokens.AUDIENCE);
        registry.add("app.auth.signing-key", () -> TestTokens.PRIVATE_PEM);
        registry.add("app.metrics-token", () -> METRICS_TOKEN);
        registry.add("app.mail.host", () -> "");
        registry.add("app.body-limit", () -> "1KiB");
        registry.add("app.rate-limit.default-rule", () -> "6000/1m,1000");
    }
}
