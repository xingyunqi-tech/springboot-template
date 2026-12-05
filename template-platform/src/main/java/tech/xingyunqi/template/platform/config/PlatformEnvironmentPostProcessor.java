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
import org.springframework.util.StringUtils;
import tech.xingyunqi.template.platform.observability.JsonLogFormatter;

/**
 * 约定 §9 变量到 Spring 配置：{@code DATABASE_URL} → {@code spring.datasource.*}；{@code REDIS_URL} →
 * {@code spring.data.redis.url}，未设置时不装配 Redis；{@code LOG_FORMAT=json} → 结构化控制台日志。
 */
public final class PlatformEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    public static final String SOURCE = "platform-environment";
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
        } else if (!StringUtils.hasText(environment.getProperty("spring.data.redis.url"))) {
            Set<String> excludes = new LinkedHashSet<>(Binder.get(environment)
                    .bind("spring.autoconfigure.exclude", Bindable.listOf(String.class))
                    .orElse(List.of()));
            excludes.addAll(REDIS_AUTO_CONFIGURATIONS);
            excludes.remove("");
            properties.put("spring.autoconfigure.exclude", String.join(",", excludes));
            properties.put("management.health.redis.enabled", "false");
        }
        if ("json".equals(environment.getProperty("LOG_FORMAT"))) {
            properties.put("logging.structured.format.console", JsonLogFormatter.class.getName());
        }
        if (!properties.isEmpty()) {
            environment.getPropertySources().addFirst(new MapPropertySource(SOURCE, properties));
        }
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}
