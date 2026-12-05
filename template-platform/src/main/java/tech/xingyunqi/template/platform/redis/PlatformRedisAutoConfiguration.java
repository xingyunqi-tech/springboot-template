package tech.xingyunqi.template.platform.redis;

import java.time.Clock;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.cache.autoconfigure.RedisCacheManagerBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.core.StringRedisTemplate;
import tech.xingyunqi.template.platform.config.PlatformAutoConfiguration;

/** {@link LockService} 与 Spring Cache 的 Redis 键前缀 {@code {service}:cache:}。 */
@AutoConfiguration(
        after = PlatformAutoConfiguration.class,
        beforeName = "org.springframework.boot.cache.autoconfigure.CacheAutoConfiguration")
public final class PlatformRedisAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    LockService lockService(ObjectProvider<StringRedisTemplate> redis, RedisKeys keys, Clock clock) {
        return new LockService(redis.getIfAvailable(), keys, clock);
    }

    @Bean
    @ConditionalOnClass(RedisCacheManagerBuilderCustomizer.class)
    RedisCacheManagerBuilderCustomizer platformRedisCachePrefix(RedisKeys keys) {
        return builder -> builder.cacheDefaults(builder.cacheDefaults().prefixCacheNameWith(keys.key("cache:")));
    }
}
