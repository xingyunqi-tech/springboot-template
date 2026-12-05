package tech.xingyunqi.template.platform;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.security.web.SecurityFilterChain;
import tech.xingyunqi.template.platform.ratelimit.RateLimits;
import tech.xingyunqi.template.platform.security.PublicEndpoints;
import tech.xingyunqi.template.platform.security.RevocationStore;
import tech.xingyunqi.template.platform.security.password.PasswordHashing;
import tech.xingyunqi.template.platform.testapp.PlatformTestApplication;
import tech.xingyunqi.template.platform.testapp.TestTokens;
import tech.xingyunqi.template.platform.web.ErrorWriter;

@ResourceLock(PlatformTestApplication.SPRING_BOOT_LOGGING)
class NonWebContextTest {

    @Test
    void startsWithoutWebServerAndKeepsNonWebBeans() {
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(PlatformTestApplication.class)
                .web(WebApplicationType.NONE)
                .properties(
                        "app.service-name=platform-test",
                        "app.auth.issuer=" + TestTokens.ISSUER,
                        "app.auth.audience=" + TestTokens.AUDIENCE,
                        "app.mail.host=")
                .properties(java.util.Map.of("app.auth.signing-key", TestTokens.PRIVATE_PEM))
                .run()) {
            assertThat(context.getBeansOfType(PasswordHashing.class)).hasSize(1);
            assertThat(context.getBeansOfType(RevocationStore.class)).hasSize(1);
            assertThat(context.getBeansOfType(RateLimits.class)).hasSize(1);
            assertThat(context.getBeansOfType(SecurityFilterChain.class)).isEmpty();
            assertThat(context.getBeansOfType(PublicEndpoints.class)).isEmpty();
            assertThat(context.getBeansOfType(ErrorWriter.class)).isEmpty();
        }
    }
}
