package tech.xingyunqi.template.platform.config;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.springframework.core.env.PropertyResolver;
import org.springframework.util.StringUtils;

/**
 * 约定 §8 的标准 {@code OTEL_*} 变量到 Spring Boot 配置：{@code OTEL_SDK_DISABLED}、{@code OTEL_EXPORTER_OTLP_ENDPOINT}、
 * {@code OTEL_EXPORTER_OTLP_PROTOCOL}（{@code http/protobuf} / {@code grpc}）、{@code OTEL_TRACES_SAMPLER_ARG}；
 * {@code app.metrics-exporter}（{@code prometheus} / {@code otlp} / {@code none}）决定 Prometheus 拉取、OTLP 推送或不导出；OTLP 指标只支持
 * {@code http/protobuf}。
 */
final class OpenTelemetryEnvironment {

    static final String SDK_DISABLED = "OTEL_SDK_DISABLED";
    static final String ENDPOINT = "OTEL_EXPORTER_OTLP_ENDPOINT";
    static final String PROTOCOL = "OTEL_EXPORTER_OTLP_PROTOCOL";
    static final String SAMPLER_ARG = "OTEL_TRACES_SAMPLER_ARG";

    private OpenTelemetryEnvironment() {}

    /** 由已设置的变量得出的配置，优先级高于应用配置。 */
    static Map<String, Object> overrides(PropertyResolver environment, String metricsExporter) {
        Map<String, Object> properties = new LinkedHashMap<>();
        String endpoint = environment.getProperty(ENDPOINT);
        if (StringUtils.hasText(endpoint)) {
            boolean grpc = grpc(environment);
            if (grpc && "otlp".equals(metricsExporter)) {
                throw new IllegalStateException(
                        "OTEL_METRICS_EXPORTER=otlp requires OTEL_EXPORTER_OTLP_PROTOCOL=http/protobuf");
            }
            String base = endpoint.endsWith("/") ? endpoint.substring(0, endpoint.length() - 1) : endpoint;
            properties.put("management.opentelemetry.tracing.export.otlp.endpoint", grpc ? base : base + "/v1/traces");
            properties.put("management.opentelemetry.tracing.export.otlp.transport", grpc ? "grpc" : "http");
            properties.put("management.otlp.metrics.export.url", base + "/v1/metrics");
        }
        String sampler = environment.getProperty(SAMPLER_ARG);
        if (StringUtils.hasText(sampler)) {
            properties.put("management.tracing.sampling.probability", sampler.strip());
        }
        if (disabled(environment)) {
            properties.put("management.opentelemetry.enabled", "false");
            properties.put("management.tracing.export.enabled", "false");
            properties.put("management.otlp.metrics.export.enabled", "false");
        }
        return properties;
    }

    /** 最低优先级的默认值；未设置端点时只关闭 OTLP 导出，W3C 传播与日志关联保留。 */
    static Map<String, Object> defaults(PropertyResolver environment, String metricsExporter) {
        boolean exporting = StringUtils.hasText(environment.getProperty(ENDPOINT)) && !disabled(environment);
        Map<String, Object> defaults = new LinkedHashMap<>();
        defaults.put("management.tracing.sampling.probability", "1.0");
        defaults.put("management.tracing.export.otlp.enabled", Boolean.toString(exporting));
        defaults.put(
                "management.otlp.metrics.export.enabled",
                Boolean.toString(exporting && "otlp".equals(metricsExporter)));
        defaults.put(
                "management.prometheus.metrics.export.enabled", Boolean.toString("prometheus".equals(metricsExporter)));
        defaults.put("management.logging.export.otlp.enabled", "false");
        defaults.put("management.metrics.distribution.percentiles-histogram.http.server.request.duration", "true");
        return defaults;
    }

    private static boolean disabled(PropertyResolver environment) {
        return "true".equalsIgnoreCase(environment.getProperty(SDK_DISABLED, "").strip());
    }

    private static boolean grpc(PropertyResolver environment) {
        return "grpc".equals(environment.getProperty(PROTOCOL, "").strip().toLowerCase(Locale.ROOT));
    }
}
