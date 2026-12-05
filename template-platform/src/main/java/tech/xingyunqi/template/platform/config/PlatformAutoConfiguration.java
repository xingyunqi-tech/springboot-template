package tech.xingyunqi.template.platform.config;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.actuate.autoconfigure.web.server.ManagementServerProperties;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.util.StringUtils;
import tech.xingyunqi.template.platform.ratelimit.ClientIps;
import tech.xingyunqi.template.platform.redis.RedisKeys;

/** 公共配置、{@link Clock}、Redis 键前缀、客户端 IP 解析与 {@code APP_ENV=production} 的必填项检查。 */
@AutoConfiguration
@EnableConfigurationProperties(PlatformProperties.class)
public final class PlatformAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    @ConditionalOnMissingBean
    RedisKeys redisKeys(PlatformProperties properties) {
        return new RedisKeys(properties.serviceName());
    }

    @Bean
    @ConditionalOnMissingBean
    ClientIps clientIps(PlatformProperties properties) {
        return new ClientIps(properties.trustedProxies());
    }

    @Bean
    SmartInitializingSingleton platformProductionRequirements(
            PlatformProperties properties,
            ObjectProvider<RedisConnectionFactory> redis,
            ObjectProvider<ManagementServerProperties> management) {
        return () -> {
            if (properties.production()) {
                ManagementServerProperties server = management.getIfAvailable();
                List<String> missing = missingInProduction(
                        properties, redis.getIfAvailable() != null, server != null && server.getPort() != null);
                if (!missing.isEmpty()) {
                    throw new IllegalStateException("APP_ENV=production requires " + String.join(", ", missing));
                }
            }
        };
    }

    static List<String> missingInProduction(
            PlatformProperties properties, boolean redisConfigured, boolean managementPortConfigured) {
        List<String> missing = new ArrayList<>();
        if (!redisConfigured) {
            missing.add("REDIS_URL");
        }
        if (properties.corsOrigins().isEmpty()) {
            missing.add("CORS_ORIGINS");
        }
        if ("prometheus".equals(properties.metricsExporter())
                && !StringUtils.hasText(properties.metricsToken())
                && !managementPortConfigured) {
            missing.add("METRICS_TOKEN or MANAGEMENT_PORT");
        }
        return missing;
    }
}
