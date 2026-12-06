package tech.xingyunqi.template.sessions.persistence;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.jdbc.repository.config.EnableJdbcRepositories;
import tech.xingyunqi.template.platform.config.ConditionalOnText;

/** 会话与 refresh 仓库，只在签发角色装配。 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnText("app.auth.signing-key")
@EnableJdbcRepositories(basePackageClasses = SessionRepositories.class)
class SessionRepositories {}
