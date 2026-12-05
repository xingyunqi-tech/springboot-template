package tech.xingyunqi.template.platform.observability;

import io.sentry.EventProcessor;
import java.time.Clock;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.observation.OpenTelemetryServerRequestObservationConvention;
import org.springframework.http.server.observation.ServerRequestObservationConvention;
import tech.xingyunqi.template.platform.config.PlatformAutoConfiguration;
import tech.xingyunqi.template.platform.web.PlatformWeb;

/** 约定 §8：访问日志、HTTP 指标的 OpenTelemetry 语义约定与 Sentry 事件的 {@code request_id} 标签。 */
@AutoConfiguration(after = PlatformAutoConfiguration.class)
public final class PlatformObservabilityAutoConfiguration {

    @Bean
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    FilterRegistrationBean<AccessLogFilter> accessLogFilter(Clock clock) {
        FilterRegistrationBean<AccessLogFilter> registration = new FilterRegistrationBean<>(new AccessLogFilter(clock));
        registration.setOrder(PlatformWeb.ACCESS_LOG_FILTER_ORDER);
        return registration;
    }

    @Bean
    @ConditionalOnMissingBean(ServerRequestObservationConvention.class)
    OpenTelemetryServerRequestObservationConvention serverRequestObservationConvention() {
        return new OpenTelemetryServerRequestObservationConvention();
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
