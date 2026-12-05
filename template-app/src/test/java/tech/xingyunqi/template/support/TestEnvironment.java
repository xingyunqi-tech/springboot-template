package tech.xingyunqi.template.support;

import java.util.HashMap;
import java.util.Map;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * 每个测试上下文：克隆的独立数据库（{@code DATABASE_URL}）、共用 Redis（{@code REDIS_URL}）与运行时生成的签名密钥。先于配置文件加载执行，
 * {@code test.infrastructure=false}、{@code test.database=empty}（空库）与 {@code test.signing-key=false}（验证角色）只能经系统属性、
 * {@code SpringApplicationBuilder.properties} 或 {@code @SpringBootTest(properties)} 设置。
 */
public final class TestEnvironment implements EnvironmentPostProcessor, Ordered {

    public static final String METRICS_TOKEN = "metrics-token-for-tests";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        if ("false".equals(environment.getProperty("test.infrastructure"))) {
            return;
        }
        Map<String, Object> properties = new HashMap<>();
        String database = "empty".equals(environment.getProperty("test.database"))
                ? TestInfrastructure.createEmptyDatabase()
                : TestInfrastructure.cloneDatabase();
        properties.put("DATABASE_URL", TestInfrastructure.databaseUrl(database));
        properties.put("REDIS_URL", TestInfrastructure.redisUrl());
        if (!"false".equals(environment.getProperty("test.signing-key"))) {
            properties.put("app.auth.signing-key", TestKeys.PRIVATE_PEM);
        }
        environment.getPropertySources().addFirst(new MapPropertySource("testInfrastructure", properties));
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }
}
