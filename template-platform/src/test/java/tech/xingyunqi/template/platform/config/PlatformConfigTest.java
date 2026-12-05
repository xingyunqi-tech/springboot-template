package tech.xingyunqi.template.platform.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

class PlatformConfigTest {

    @Configuration(proxyBeanMethods = false)
    static class Guarded {

        @Bean
        @ConditionalOnText("app.value")
        String guarded() {
            return "present";
        }
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withUserConfiguration(Guarded.class);

    @Test
    void conditionMatchesOnlyNonBlankValues() {
        runner.run(context -> assertThat(context).doesNotHaveBean("guarded"));
        runner.withPropertyValues("app.value=")
                .run(context -> assertThat(context).doesNotHaveBean("guarded"));
        runner.withPropertyValues("app.value=  ")
                .run(context -> assertThat(context).doesNotHaveBean("guarded"));
        runner.withPropertyValues("app.value=x")
                .run(context -> assertThat(context).hasBean("guarded"));
    }

    @Test
    void excludesOnlyPlatformPackagesFromComponentScan() {
        assertThat(PlatformTypeExcludeFilter.isPlatformClass("tech.xingyunqi.template.platform.web.ApiResponseAdvice"))
                .isTrue();
        assertThat(PlatformTypeExcludeFilter.isPlatformClass(
                        "tech.xingyunqi.template.platform.security.password.PasswordHashing"))
                .isTrue();
        assertThat(PlatformTypeExcludeFilter.isPlatformClass("tech.xingyunqi.template.platform.testapp.TestController"))
                .isFalse();
        assertThat(PlatformTypeExcludeFilter.isPlatformClass("tech.xingyunqi.template.users.UsersController"))
                .isFalse();
    }

    @Test
    void listsMissingProductionRequirements() {
        PlatformProperties bare = properties("production", List.of(), null, "prometheus");
        assertThat(PlatformAutoConfiguration.missingInProduction(bare, false, false))
                .containsExactly("REDIS_URL", "CORS_ORIGINS", "METRICS_TOKEN or MANAGEMENT_PORT");
        PlatformProperties otlp = properties("production", List.of("https://app.example.com"), null, "otlp");
        assertThat(PlatformAutoConfiguration.missingInProduction(otlp, true, false))
                .isEmpty();
        PlatformProperties token = properties("production", List.of("https://app.example.com"), "t", "prometheus");
        assertThat(PlatformAutoConfiguration.missingInProduction(token, true, false))
                .isEmpty();
        assertThat(PlatformAutoConfiguration.missingInProduction(bare, true, true))
                .containsExactly("CORS_ORIGINS");
    }

    @Test
    void disablesDocumentationByDefaultInProduction() {
        assertThat(docs(Map.of("app.env", "production"))).isEqualTo("false");
        assertThat(docs(Map.of("app.env", "development"))).isEqualTo("true");
        assertThat(docs(Map.of())).isEqualTo("true");
        assertThat(docs(Map.of("app.env", "production", "app.docs-enabled", "true")))
                .isEqualTo("true");
    }

    private static Object docs(Map<String, Object> values) {
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new MapPropertySource("test", values));
        return PlatformEnvironmentPostProcessor.defaults(environment, PlatformConfigTest.class.getClassLoader())
                .get("springdoc.api-docs.enabled");
    }

    private static PlatformProperties properties(
            String env, List<String> cors, String metricsToken, String metricsExporter) {
        return new PlatformProperties(env, "zh", "svc", "1MiB", cors, "0", metricsToken, null, metricsExporter);
    }

    private static StandardEnvironment environment(Map<String, Object> properties) {
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new MapPropertySource("test", properties));
        return environment;
    }

    @Test
    void treatsBlankAndEmptyDefaultPlaceholdersAsUnconfigured() {
        String name = "spring.data.redis.url";
        assertThat(PlatformEnvironmentPostProcessor.isConfigured(environment(Map.of()), name))
                .isFalse();
        assertThat(PlatformEnvironmentPostProcessor.isConfigured(environment(Map.of(name, "")), name))
                .isFalse();
        assertThat(PlatformEnvironmentPostProcessor.isConfigured(
                        environment(Map.of(name, "${PLATFORM_TEST_UNSET_REDIS_URL:}")), name))
                .isFalse();
        assertThat(PlatformEnvironmentPostProcessor.isConfigured(environment(Map.of(name, "redis://x")), name))
                .isTrue();
        assertThat(PlatformEnvironmentPostProcessor.isConfigured(
                        environment(Map.of(name, "${platform.test.unresolvable}")), name))
                .isTrue();
    }

    @Test
    void usesHighestPrecedenceSourceForRedisUrl() {
        StandardEnvironment environment = environment(Map.of("spring.data.redis.url", "redis://x"));
        environment
                .getPropertySources()
                .addFirst(new MapPropertySource("override", Map.of("spring.data.redis.url", "")));
        assertThat(PlatformEnvironmentPostProcessor.isConfigured(environment, "spring.data.redis.url"))
                .isFalse();
    }
}
