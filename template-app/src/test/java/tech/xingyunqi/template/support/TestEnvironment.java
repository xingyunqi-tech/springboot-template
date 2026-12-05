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
 * {@code test.infrastructure=false} 只能经系统属性或 {@code @SpringBootTest(properties)} 设置。
 */
public final class TestEnvironment implements EnvironmentPostProcessor, Ordered {

    public static final String METRICS_TOKEN = "metrics-token-for-tests";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        if ("false".equals(environment.getProperty("test.infrastructure"))) {
            return;
        }
        Map<String, Object> properties = new HashMap<>();
        properties.put("DATABASE_URL", TestInfrastructure.databaseUrl(TestInfrastructure.cloneDatabase()));
        properties.put("REDIS_URL", TestInfrastructure.redisUrl());
        properties.put("app.auth.signing-key", TestKeys.PRIVATE_PEM);
        environment.getPropertySources().addFirst(new MapPropertySource("testInfrastructure", properties));
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }
}
