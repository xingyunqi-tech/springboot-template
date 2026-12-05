package tech.xingyunqi.template.platform.idempotency;

import java.time.Clock;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import tech.xingyunqi.template.platform.config.PlatformAutoConfiguration;
import tech.xingyunqi.template.platform.ratelimit.ClientIps;
import tech.xingyunqi.template.platform.redis.RedisKeys;
import tech.xingyunqi.template.platform.web.PlatformWeb;
import tools.jackson.databind.json.JsonMapper;

/** 约定 §6 {@code Idempotency-Key}：存储（有 Redis 用 Redis，否则进程内）、过滤器、拦截器与文档中的请求头声明。 */
@AutoConfiguration(after = PlatformAutoConfiguration.class)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public final class PlatformIdempotencyAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    IdempotencyStore idempotencyStore(ObjectProvider<StringRedisTemplate> redis, JsonMapper jsonMapper, Clock clock) {
        StringRedisTemplate template = redis.getIfAvailable();
        return template == null ? new MemoryIdempotencyStore(clock) : new RedisIdempotencyStore(template, jsonMapper);
    }

    @Bean
    FilterRegistrationBean<IdempotencyFilter> idempotencyFilter() {
        FilterRegistrationBean<IdempotencyFilter> registration = new FilterRegistrationBean<>(new IdempotencyFilter());
        registration.setOrder(PlatformWeb.IDEMPOTENCY_FILTER_ORDER);
        return registration;
    }

    @Bean
    IdempotencyOperationCustomizer idempotencyOperationCustomizer() {
        return new IdempotencyOperationCustomizer();
    }

    @Bean
    WebMvcConfigurer platformIdempotencyWebMvcConfigurer(
            IdempotencyStore store, RedisKeys keys, ClientIps clientIps, JsonMapper jsonMapper) {
        return new WebMvcConfigurer() {
            @Override
            public void addInterceptors(InterceptorRegistry registry) {
                registry.addInterceptor(new IdempotencyInterceptor(store, keys, clientIps, jsonMapper))
                        .order(IdempotencyInterceptor.ORDER);
            }
        };
    }
}
