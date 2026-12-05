package tech.xingyunqi.template.support;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;

/** 签发角色的完整应用上下文：独立数据库、共用 Redis、MockMvc（见 {@link TestEnvironment}）。 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@ResourceLock(TestInfrastructure.SPRING_BOOT_LOGGING)
@SpringBootTest
@AutoConfigureMockMvc
public @interface AppTest {}
