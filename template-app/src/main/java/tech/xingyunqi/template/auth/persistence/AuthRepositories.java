package tech.xingyunqi.template.auth.persistence;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.jdbc.repository.config.EnableJdbcRepositories;
import tech.xingyunqi.template.platform.config.ConditionalOnText;

/** 一次性令牌仓库，只在签发角色装配。 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnText("app.auth.signing-key")
@EnableJdbcRepositories(basePackageClasses = AuthRepositories.class)
class AuthRepositories {}
