package tech.xingyunqi.template.jobs;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

/** {@code @Async} 使用 Spring Boot 的 {@code applicationTaskExecutor}（虚拟线程）。 */
@Configuration(proxyBeanMethods = false)
@EnableAsync
class AsyncConfiguration {}
