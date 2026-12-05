package tech.xingyunqi.template.platform.config;

import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;

/** 注册 {@link PlatformTypeExcludeFilter}，组件扫描时即可生效。 */
public final class PlatformContextInitializer implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    static final String FILTER_BEAN = "platformTypeExcludeFilter";

    @Override
    public void initialize(ConfigurableApplicationContext context) {
        if (!context.getBeanFactory().containsSingleton(FILTER_BEAN)) {
            context.getBeanFactory().registerSingleton(FILTER_BEAN, new PlatformTypeExcludeFilter());
        }
    }
}
