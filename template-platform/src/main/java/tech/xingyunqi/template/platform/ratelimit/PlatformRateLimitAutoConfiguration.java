package tech.xingyunqi.template.platform.ratelimit;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import tech.xingyunqi.template.platform.config.PlatformAutoConfiguration;
import tech.xingyunqi.template.platform.config.PlatformProperties;
import tech.xingyunqi.template.platform.web.PlatformWeb;

/** 约定 §7、§11.6：GCRA 存储（有 Redis 用 Redis，否则进程内）、规则表与按注解计数的拦截器。 */
@AutoConfiguration(after = PlatformAutoConfiguration.class)
@EnableConfigurationProperties(RateLimitProperties.class)
public final class PlatformRateLimitAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    RateLimitStore rateLimitStore(ObjectProvider<StringRedisTemplate> redis, Clock clock) {
        StringRedisTemplate template = redis.getIfAvailable();
        return template == null ? new MemoryRateLimitStore(clock) : new RedisRateLimitStore(template);
    }

    @Bean
    @ConditionalOnMissingBean
    RateLimits rateLimits(RateLimitStore store, RateLimitProperties properties, ObjectProvider<MeterRegistry> meters) {
        return new RateLimits(store, properties.enabled(), meters.getIfAvailable());
    }

    @Bean
    @ConditionalOnMissingBean
    RateLimitRules rateLimitRules(
            PlatformProperties platform,
            RateLimitProperties properties,
            ObjectProvider<RateLimitRules.Contributor> contributors) {
        return new RateLimitRules(
                platform.serviceName(),
                properties.defaultRule(),
                contributors.orderedStream().toList());
    }

    @Bean
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    WebMvcConfigurer platformRateLimitWebMvcConfigurer(RateLimits limits, RateLimitRules rules, ClientIps clientIps) {
        return new WebMvcConfigurer() {
            @Override
            public void addInterceptors(InterceptorRegistry registry) {
                registry.addInterceptor(new RateLimitInterceptor(limits, rules, clientIps))
                        .order(PlatformWeb.RATE_LIMIT_INTERCEPTOR_ORDER);
            }
        };
    }
}
