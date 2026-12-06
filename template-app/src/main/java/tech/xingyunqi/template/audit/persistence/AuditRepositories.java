package tech.xingyunqi.template.audit.persistence;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.jdbc.repository.config.EnableJdbcRepositories;

/** 审计仓库。 */
@Configuration(proxyBeanMethods = false)
@EnableJdbcRepositories(basePackageClasses = AuditRepositories.class)
class AuditRepositories {}
