package tech.xingyunqi.template.platform.config;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.util.StringUtils;
import tech.xingyunqi.template.platform.observability.JsonLogFormatter;

/**
 * 约定 §9 变量到 Spring 配置：{@code DATABASE_URL} → {@code spring.datasource.*}；{@code REDIS_URL} →
 * {@code spring.data.redis.url}，未设置时不装配 Redis；{@code LOG_FORMAT=json} → 结构化控制台日志。另以最低优先级提供消息文件、
 * {@code /openapi.json}、{@code /docs}（{@code app.docs-enabled}，未设置时生产关闭）、运维端点（约定 §1）与
 * OpenTelemetry（{@link OpenTelemetryEnvironment}）的默认值。
 */
public final class PlatformEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    public static final String SOURCE = "platform-environment";
    public static final String DEFAULTS = "platform-defaults";
    public static final String MESSAGES = "platform/messages";
    static final Set<String> REDIS_AUTO_CONFIGURATIONS = Set.of(
            "org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration",
            "org.springframework.boot.data.redis.autoconfigure.DataRedisReactiveAutoConfiguration",
            "org.springframework.boot.data.redis.autoconfigure.DataRedisRepositoriesAutoConfiguration");

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        Map<String, Object> properties = new LinkedHashMap<>();
        String databaseUrl = environment.getProperty("DATABASE_URL");
        if (StringUtils.hasText(databaseUrl)) {
            DatabaseUrl parsed = DatabaseUrl.parse(databaseUrl);
            properties.put("spring.datasource.url", parsed.jdbcUrl());
            if (parsed.username() != null) {
                properties.put("spring.datasource.username", parsed.username());
            }
            if (parsed.password() != null) {
                properties.put("spring.datasource.password", parsed.password());
            }
        }
        String redisUrl = environment.getProperty("REDIS_URL");
        if (StringUtils.hasText(redisUrl)) {
            properties.put("spring.data.redis.url", redisUrl);
        } else if (!isConfigured(environment, "spring.data.redis.url")) {
            Set<String> excludes = new LinkedHashSet<>(Binder.get(environment)
                    .bind("spring.autoconfigure.exclude", Bindable.listOf(String.class))
                    .orElse(List.of()));
            excludes.addAll(REDIS_AUTO_CONFIGURATIONS);
            excludes.remove("");
            properties.put("spring.autoconfigure.exclude", String.join(",", excludes));
            properties.put("management.health.redis.enabled", "false");
        }
        properties.putAll(OpenTelemetryEnvironment.overrides(
                environment,
                Binder.get(environment)
                        .bind("app.metrics-exporter", String.class)
                        .orElse("prometheus")));
        if ("json".equals(environment.getProperty("LOG_FORMAT"))) {
            properties.put("logging.structured.format.console", JsonLogFormatter.class.getName());
        }
        if (!properties.isEmpty()) {
            environment.getPropertySources().addFirst(new MapPropertySource(SOURCE, properties));
        }
        environment
                .getPropertySources()
                .addLast(new MapPropertySource(DEFAULTS, defaults(environment, application.getClassLoader())));
    }

    static Map<String, Object> defaults(ConfigurableEnvironment environment, ClassLoader classLoader) {
        Binder binder = Binder.get(environment);
        boolean production =
                "production".equals(binder.bind("app.env", String.class).orElse("development"));
        String docs =
                Boolean.toString(binder.bind("app.docs-enabled", Boolean.class).orElse(!production));
        String metricsExporter =
                binder.bind("app.metrics-exporter", String.class).orElse("prometheus");
        Map<String, Object> defaults = new LinkedHashMap<>();
        defaults.put(
                "spring.messages.basename", hasApplicationMessages(classLoader) ? "messages," + MESSAGES : MESSAGES);
        defaults.put("spring.messages.fallback-to-system-locale", "false");
        defaults.put("springdoc.api-docs.path", "/openapi.json");
        defaults.put("springdoc.api-docs.enabled", docs);
        defaults.put("scalar.enabled", docs);
        defaults.put("scalar.path", "/docs");
        defaults.put("sentry.environment", binder.bind("app.env", String.class).orElse("development"));
        defaults.put("sentry.send-default-pii", "false");
        defaults.put("server.error.include-stacktrace", "never");
        defaults.put("server.error.include-message", "never");
        defaults.put("management.endpoints.web.base-path", "/");
        defaults.put(
                "management.endpoints.web.exposure.include",
                "prometheus".equals(metricsExporter) ? "health,prometheus" : "health");
        defaults.put("management.endpoints.web.path-mapping.prometheus", "metrics");
        defaults.put("management.endpoint.health.probes.enabled", "true");
        defaults.put("management.endpoint.health.validate-group-membership", "false");
        defaults.put("management.endpoint.health.group.live.include", "livenessState");
        defaults.put("management.endpoint.health.group.ready.include", "readinessState,db,redis");
        defaults.putAll(OpenTelemetryEnvironment.defaults(environment, metricsExporter));
        return defaults;
    }

    /** 取最高优先级来源的原值做非严格占位符解析；无法解析的占位符视为已配置。 */
    static boolean isConfigured(ConfigurableEnvironment environment, String name) {
        for (PropertySource<?> source : environment.getPropertySources()) {
            Object value = source.getProperty(name);
            if (value != null) {
                return StringUtils.hasText(environment.resolvePlaceholders(value.toString()));
            }
        }
        return false;
    }

    static boolean hasApplicationMessages(ClassLoader classLoader) {
        for (String name : List.of("messages.properties", "messages_zh.properties", "messages_en.properties")) {
            if (classLoader.getResource(name) != null) {
                return true;
            }
        }
        return false;
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}
