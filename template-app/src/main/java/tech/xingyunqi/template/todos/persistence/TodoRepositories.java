package tech.xingyunqi.template.todos.persistence;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.jdbc.repository.config.EnableJdbcRepositories;

/** todos 仓库。 */
@Configuration(proxyBeanMethods = false)
@EnableJdbcRepositories(basePackageClasses = TodoRepositories.class)
class TodoRepositories {}
