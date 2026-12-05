package tech.xingyunqi.template.platform.testapp;

import java.util.List;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import tech.xingyunqi.template.platform.ratelimit.RateLimitRule;
import tech.xingyunqi.template.platform.ratelimit.RateLimitRules;

@SpringBootApplication
public class PlatformTestApplication {

    /** 启动 Spring Boot 应用的测试类共用的锁：Spring Boot 初始化 Logback 不是线程安全的，同一 JVM 内不能并发启动。 */
    public static final String SPRING_BOOT_LOGGING = "spring-boot-logging";

    @Bean
    RateLimitRules.Contributor testRateLimitRules() {
        return () -> List.of(RateLimitRule.parse(TestController.TIGHT_RULE, "1/1h,2", false));
    }
}
