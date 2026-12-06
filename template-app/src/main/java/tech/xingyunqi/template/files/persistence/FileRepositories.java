package tech.xingyunqi.template.files.persistence;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.jdbc.repository.config.EnableJdbcRepositories;

/** 文件仓库。 */
@Configuration(proxyBeanMethods = false)
@EnableJdbcRepositories(basePackageClasses = FileRepositories.class)
class FileRepositories {}
