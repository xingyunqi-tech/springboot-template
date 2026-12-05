package tech.xingyunqi.template.cli;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.Environment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.util.StringUtils;

/**
 * {@code APP_ROLE}：{@code api}（默认，含空值）启动 Web；{@code worker} 不启动 Web、常驻运行后台任务，连接池上限为
 * {@code WORKER_DATABASE_POOL_SIZE}；{@code migrate} 执行 Flyway 迁移后退出；{@code seed} 执行后退出。迁移目录总含 {@code common}，签发角色（设置了
 * {@code AUTH_SIGNING_KEY}）另含 {@code identity}。
 */
public enum AppRole {
    API,
    WORKER,
    MIGRATE,
    SEED;

    public static final String PROPERTY = "APP_ROLE";
    static final String COMMON_MIGRATIONS = "classpath:db/migration/common";
    static final String IDENTITY_MIGRATIONS = "classpath:db/migration/identity";

    public static AppRole of(Environment environment) {
        String value = environment.getProperty(PROPERTY, "").strip().toLowerCase(Locale.ROOT);
        if (value.isEmpty()) {
            return API;
        }
        for (AppRole role : values()) {
            if (role.value().equals(value)) {
                return role;
            }
        }
        throw new IllegalStateException("APP_ROLE must be api, worker, migrate or seed; got \"" + value + "\"");
    }

    public String value() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** 执行一次后退出的角色。 */
    public boolean oneShot() {
        return this == MIGRATE || this == SEED;
    }

    static String migrationLocations(Environment environment) {
        return StringUtils.hasText(environment.getProperty("app.auth.signing-key"))
                ? COMMON_MIGRATIONS + "," + IDENTITY_MIGRATIONS
                : COMMON_MIGRATIONS;
    }

    Map<String, Object> overrides(Environment environment) {
        Map<String, Object> overrides = new LinkedHashMap<>();
        overrides.put("spring.flyway.locations", migrationLocations(environment));
        if (this != API) {
            overrides.put("spring.main.web-application-type", "none");
        }
        if (this == WORKER) {
            overrides.put("spring.main.keep-alive", "true");
            overrides.put("spring.datasource.hikari.maximum-pool-size", "${WORKER_DATABASE_POOL_SIZE:10}");
        }
        if (this == MIGRATE) {
            overrides.put("spring.flyway.enabled", "true");
        }
        return overrides;
    }

    /** 按 {@code APP_ROLE} 覆盖 Web 类型、连接池与迁移配置。 */
    public static final class EnvironmentProcessor implements EnvironmentPostProcessor {

        @Override
        public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
            environment
                    .getPropertySources()
                    .addFirst(new MapPropertySource("appRole", of(environment).overrides(environment)));
        }
    }
}
