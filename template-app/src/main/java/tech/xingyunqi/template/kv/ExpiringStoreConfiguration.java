package tech.xingyunqi.template.kv;

import java.time.Clock;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;

@Configuration(proxyBeanMethods = false)
class ExpiringStoreConfiguration {

    @Bean
    ExpiringStore expiringStore(ObjectProvider<StringRedisTemplate> redis, Clock clock) {
        StringRedisTemplate template = redis.getIfAvailable();
        return template == null ? new MemoryExpiringStore(clock) : new RedisExpiringStore(template);
    }
}
