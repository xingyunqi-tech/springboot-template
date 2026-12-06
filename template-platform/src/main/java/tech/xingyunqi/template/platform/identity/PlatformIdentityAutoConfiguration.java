package tech.xingyunqi.template.platform.identity;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tools.jackson.databind.json.JsonMapper;

/** 验证角色（{@code AUTH_JWKS_URL}）的 {@link UserDeletedHandler}。 */
@AutoConfiguration
@ConditionalOnText("app.auth.jwks-url")
public final class PlatformIdentityAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    UserDeletedHandler userDeletedHandler(ObjectProvider<UserDataCleaner> cleaners, JsonMapper json) {
        return new UserDeletedHandler(cleaners.orderedStream().toList(), json);
    }
}
