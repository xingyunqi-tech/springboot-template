package tech.xingyunqi.template.platform.observability;

import io.sentry.EventProcessor;
import java.time.Clock;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tech.xingyunqi.template.platform.config.PlatformAutoConfiguration;
import tech.xingyunqi.template.platform.web.PlatformWeb;

/** 约定 §8：访问日志与 Sentry 事件的 {@code request_id} 标签。 */
@AutoConfiguration(after = PlatformAutoConfiguration.class)
public final class PlatformObservabilityAutoConfiguration {

    @Bean
    FilterRegistrationBean<AccessLogFilter> accessLogFilter(Clock clock) {
        FilterRegistrationBean<AccessLogFilter> registration = new FilterRegistrationBean<>(new AccessLogFilter(clock));
        registration.setOrder(PlatformWeb.ACCESS_LOG_FILTER_ORDER);
        return registration;
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(EventProcessor.class)
    static final class Sentry {

        @Bean
        SentryRequestIdProcessor sentryRequestIdProcessor() {
            return new SentryRequestIdProcessor();
        }
    }
}
