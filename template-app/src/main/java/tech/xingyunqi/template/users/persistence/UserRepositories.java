package tech.xingyunqi.template.users.persistence;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.jdbc.repository.config.EnableJdbcRepositories;
import tech.xingyunqi.template.platform.config.ConditionalOnText;

/** 用户与第三方身份仓库，只在签发角色装配。 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnText("app.auth.signing-key")
@EnableJdbcRepositories(basePackageClasses = UserRepositories.class)
class UserRepositories {}
