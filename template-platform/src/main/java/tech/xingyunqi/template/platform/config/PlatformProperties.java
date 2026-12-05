package tech.xingyunqi.template.platform.config;

import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 约定 §9 公共变量：{@code APP_ENV}、{@code APP_DEFAULT_LOCALE}、{@code OTEL_SERVICE_NAME}、{@code BODY_LIMIT}、
 * {@code CORS_ORIGINS}、{@code TRUSTED_PROXIES}、{@code METRICS_TOKEN}、{@code DOCS_ENABLED}（未设置时生产关闭、其余开启）、
 * {@code OTEL_METRICS_EXPORTER}。
 */
@ConfigurationProperties("app")
public record PlatformProperties(
        @DefaultValue("development") String env,
        @DefaultValue("zh") String defaultLocale,
        String serviceName,
        @DefaultValue("1MiB") String bodyLimit,
        @DefaultValue List<String> corsOrigins,
        @DefaultValue("0") String trustedProxies,
        @Nullable String metricsToken,
        @Nullable Boolean docsEnabled,
        @DefaultValue("prometheus") String metricsExporter) {

    public PlatformProperties {
        if (serviceName == null || serviceName.isBlank()) {
            throw new IllegalArgumentException("OTEL_SERVICE_NAME must be set");
        }
        if (!List.of("development", "test", "production").contains(env)) {
            throw new IllegalArgumentException("APP_ENV must be development, test or production; got \"" + env + "\"");
        }
        if (!List.of("prometheus", "otlp", "none").contains(metricsExporter)) {
            throw new IllegalArgumentException(
                    "OTEL_METRICS_EXPORTER must be prometheus, otlp or none; got \"" + metricsExporter + "\"");
        }
        corsOrigins = corsOrigins.stream()
                .map(String::strip)
                .filter(o -> !o.isEmpty())
                .toList();
    }

    public boolean production() {
        return env.equals("production");
    }
}
