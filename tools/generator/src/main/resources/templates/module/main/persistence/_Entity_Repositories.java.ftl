package tech.xingyunqi.template.${plural}.persistence;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.jdbc.repository.config.EnableJdbcRepositories;

/** ${plural} 仓库。 */
@Configuration(proxyBeanMethods = false)
@EnableJdbcRepositories(basePackageClasses = ${Entity}Repositories.class)
class ${Entity}Repositories {}
