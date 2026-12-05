package tech.xingyunqi.template.platform.web;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.error.ErrorMvcAutoConfiguration;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Bean;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.PathMatchConfigurer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import tech.xingyunqi.template.platform.config.PlatformAutoConfiguration;
import tech.xingyunqi.template.platform.config.PlatformProperties;
import tools.jackson.databind.json.JsonMapper;

/** 约定 §1、§2、§6：API 前缀、信封、错误响应、请求 id、{@code Accept-Language}、{@code BODY_LIMIT}。 */
@AutoConfiguration(
        after = {PlatformAutoConfiguration.class, JacksonAutoConfiguration.class},
        before = {WebMvcAutoConfiguration.class, ErrorMvcAutoConfiguration.class})
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public final class PlatformWebAutoConfiguration {

    @Bean(name = DispatcherServlet.LOCALE_RESOLVER_BEAN_NAME)
    @ConditionalOnMissingBean(name = DispatcherServlet.LOCALE_RESOLVER_BEAN_NAME)
    LocaleResolver localeResolver(PlatformProperties properties) {
        return new AcceptLanguageLocaleResolver(properties.defaultLocale());
    }

    @Bean
    @ConditionalOnMissingBean
    ErrorWriter errorWriter(
            MessageSource messageSource,
            @Qualifier(DispatcherServlet.LOCALE_RESOLVER_BEAN_NAME) LocaleResolver localeResolver,
            JsonMapper jsonMapper) {
        return new ErrorWriter(messageSource, localeResolver, jsonMapper);
    }

    @Bean
    @ConditionalOnMissingBean
    GlobalExceptionHandler globalExceptionHandler(ErrorWriter errors) {
        return new GlobalExceptionHandler(errors);
    }

    @Bean
    @ConditionalOnMissingBean
    ApiResponseAdvice apiResponseAdvice(JsonMapper jsonMapper) {
        return new ApiResponseAdvice(jsonMapper);
    }

    @Bean
    @ConditionalOnMissingBean
    OpenApiDocs openApiDocs() {
        return new OpenApiDocs();
    }

    @Bean
    @ConditionalOnMissingBean(ErrorController.class)
    PlatformErrorController platformErrorController(ErrorWriter errors) {
        return new PlatformErrorController(errors);
    }

    @Bean
    FilterRegistrationBean<RequestIdFilter> requestIdFilter() {
        FilterRegistrationBean<RequestIdFilter> registration = new FilterRegistrationBean<>(new RequestIdFilter());
        registration.setOrder(PlatformWeb.REQUEST_ID_FILTER_ORDER);
        return registration;
    }

    @Bean
    FilterRegistrationBean<BodyLimitFilter> bodyLimitFilter(PlatformProperties properties, ErrorWriter errors) {
        FilterRegistrationBean<BodyLimitFilter> registration =
                new FilterRegistrationBean<>(new BodyLimitFilter(ByteSizes.parse(properties.bodyLimit()), errors));
        registration.setOrder(PlatformWeb.BODY_LIMIT_FILTER_ORDER);
        return registration;
    }

    @Bean
    WebMvcConfigurer platformWebMvcConfigurer(JsonMapper jsonMapper) {
        return new WebMvcConfigurer() {
            @Override
            public void configurePathMatch(PathMatchConfigurer configurer) {
                configurer.addPathPrefix(PlatformWeb.API_PREFIX, PlatformWebAutoConfiguration::prefixed);
            }

            @Override
            public void addInterceptors(InterceptorRegistry registry) {
                registry.addInterceptor(new VoidResponseInterceptor(jsonMapper))
                        .order(PlatformWeb.VOID_RESPONSE_INTERCEPTOR_ORDER);
            }
        };
    }

    static boolean prefixed(Class<?> type) {
        return PlatformWeb.inBasePackage(type)
                && AnnotatedElementUtils.hasAnnotation(type, RestController.class)
                && !AnnotatedElementUtils.hasAnnotation(type, NoApiPrefix.class);
    }
}
