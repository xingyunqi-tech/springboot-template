package tech.xingyunqi.template.auth;

import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.platform.config.PlatformProperties;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(IdentityProperties.class)
@ConditionalOnText("app.auth.signing-key")
class AuthConfiguration {

    @Bean
    SmartInitializingSingleton identityProductionRequirements(
            PlatformProperties platform, IdentityProperties identity) {
        return () -> {
            if (platform.production() && !StringUtils.hasText(identity.frontendUrl())) {
                throw new IllegalStateException("APP_ENV=production requires APP_FRONTEND_URL");
            }
        };
    }
}
