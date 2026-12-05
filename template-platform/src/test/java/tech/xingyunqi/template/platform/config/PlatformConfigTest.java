package tech.xingyunqi.template.platform.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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

    @Test
    void mapsOtlpEnvironmentVariables() {
        StandardEnvironment environment = environment(Map.of(
                "OTEL_EXPORTER_OTLP_ENDPOINT", "http://collector:4318/",
                "OTEL_TRACES_SAMPLER_ARG", "0.25"));
        assertThat(OpenTelemetryEnvironment.overrides(environment, "otlp"))
                .containsEntry(
                        "management.opentelemetry.tracing.export.otlp.endpoint", "http://collector:4318/v1/traces")
                .containsEntry("management.opentelemetry.tracing.export.otlp.transport", "http")
                .containsEntry("management.otlp.metrics.export.url", "http://collector:4318/v1/metrics")
                .containsEntry("management.tracing.sampling.probability", "0.25");
        assertThat(OpenTelemetryEnvironment.defaults(environment, "otlp"))
                .containsEntry("management.tracing.export.otlp.enabled", "true")
                .containsEntry("management.otlp.metrics.export.enabled", "true")
                .containsEntry("management.prometheus.metrics.export.enabled", "false")
                .doesNotContainKey("management.tracing.export.enabled");
    }

    @Test
    void usesGrpcEndpointWithoutSignalPath() {
        StandardEnvironment environment = environment(
                Map.of("OTEL_EXPORTER_OTLP_ENDPOINT", "http://collector:4317", "OTEL_EXPORTER_OTLP_PROTOCOL", "grpc"));
        assertThat(OpenTelemetryEnvironment.overrides(environment, "prometheus"))
                .containsEntry("management.opentelemetry.tracing.export.otlp.endpoint", "http://collector:4317")
                .containsEntry("management.opentelemetry.tracing.export.otlp.transport", "grpc");
        assertThatThrownBy(() -> OpenTelemetryEnvironment.overrides(environment, "otlp"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("http/protobuf");
    }

    @Test
    void disablesOnlyOtlpExportWithoutEndpoint() {
        assertThat(OpenTelemetryEnvironment.overrides(environment(Map.of()), "prometheus"))
                .isEmpty();
        assertThat(OpenTelemetryEnvironment.defaults(environment(Map.of()), "prometheus"))
                .containsEntry("management.tracing.export.otlp.enabled", "false")
                .containsEntry("management.otlp.metrics.export.enabled", "false")
                .containsEntry("management.prometheus.metrics.export.enabled", "true")
                .containsEntry("management.tracing.sampling.probability", "1.0")
                .doesNotContainKey("management.tracing.export.enabled");
        assertThat(OpenTelemetryEnvironment.defaults(environment(Map.of()), "none"))
                .containsEntry("management.prometheus.metrics.export.enabled", "false")
                .containsEntry("management.otlp.metrics.export.enabled", "false");
    }

    @Test
    void turnsOpenTelemetryOffWhenSdkDisabled() {
        StandardEnvironment disabled = environment(
                Map.of("OTEL_SDK_DISABLED", "true", "OTEL_EXPORTER_OTLP_ENDPOINT", "http://collector:4318"));
        assertThat(OpenTelemetryEnvironment.overrides(disabled, "otlp"))
                .containsEntry("management.opentelemetry.enabled", "false")
                .containsEntry("management.tracing.export.enabled", "false")
                .containsEntry("management.otlp.metrics.export.enabled", "false");
        assertThat(OpenTelemetryEnvironment.defaults(disabled, "otlp"))
                .containsEntry("management.tracing.export.otlp.enabled", "false")
                .containsEntry("management.otlp.metrics.export.enabled", "false");
    }

    @Test
    void rejectsUnknownMetricsExporter() {
        assertThatThrownBy(() -> new PlatformProperties(
                        "development", "zh", "svc", "1MiB", List.of(), "0", null, null, "Prometheus"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("OTEL_METRICS_EXPORTER");
    }

    @Test
    void defaultsSentryEnvironmentToAppEnv() {
        StandardEnvironment environment = environment(Map.of("app.env", "test"));
        assertThat(PlatformEnvironmentPostProcessor.defaults(
                        environment, getClass().getClassLoader()))
                .containsEntry("sentry.environment", "test")
                .containsEntry("sentry.send-default-pii", "false");
    }

    @Test
    void exposesOnlyHealthWhenMetricsArePushed() {
        StandardEnvironment environment = environment(Map.of("app.metrics-exporter", "otlp"));
        assertThat(PlatformEnvironmentPostProcessor.defaults(
                        environment, getClass().getClassLoader()))
                .containsEntry("management.endpoints.web.exposure.include", "health");
    }
}
